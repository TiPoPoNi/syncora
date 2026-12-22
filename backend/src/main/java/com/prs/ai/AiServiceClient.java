package com.prs.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.*;

/**
 * Resilient HTTP client communicating with the Python FastAPI AI microservice.
 * Applies strict connect/read timeouts, bounded transient retry backoff, optional
 * internal service token authentication, and deterministic fallback responses.
 */
@Slf4j
@Component
public class AiServiceClient {

    @Value("${ai.service.url:http://localhost:8000}")
    private String aiServiceUrl;

    @Value("${ai.service.max-retries:2}")
    private int maxRetries;

    @Value("${ai.service.internal-token:}")
    private String internalToken;

    private final RestTemplate restTemplate;

    @Autowired
    public AiServiceClient(
            @Value("${ai.service.timeout-ms:5000}") int timeoutMs) {
        this.restTemplate = buildRestTemplate(timeoutMs);
    }

    public AiServiceClient() {
        this(5000);
    }

    AiServiceClient(RestTemplate restTemplate, String aiServiceUrl, int maxRetries, String internalToken) {
        this.restTemplate = restTemplate;
        this.aiServiceUrl = aiServiceUrl;
        this.maxRetries = maxRetries;
        this.internalToken = internalToken;
    }

    private static RestTemplate buildRestTemplate(int timeoutMs) {
        int clampedTimeout = Math.max(500, timeoutMs);
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(clampedTimeout);
        requestFactory.setReadTimeout(clampedTimeout * 2);
        return new RestTemplate(requestFactory);
    }

    public boolean isHealthy() {
        try {
            ResponseEntity<Map> res = restTemplate.getForEntity(aiServiceUrl + "/health", Map.class);
            return res.getStatusCode().is2xxSuccessful()
                    && res.getBody() != null
                    && "healthy".equalsIgnoreCase(String.valueOf(res.getBody().get("status")));
        } catch (Exception e) {
            log.warn("AI service health check failed at {}: {}", aiServiceUrl, e.getMessage());
            return false;
        }
    }

    public Map<String, Object> chat(Map<String, Object> requestPayload) {
        String endpoint = aiServiceUrl + "/api/assistant/chat";
        Map<String, Object> result = postWithRetry(endpoint, requestPayload, "chat");
        return result != null ? result : createFallbackChatResponse(requestPayload);
    }

    public Map<String, Object> explainScenario(Map<String, Object> requestPayload) {
        String endpoint = aiServiceUrl + "/api/assistant/explain-scenario";
        Map<String, Object> result = postWithRetry(endpoint, requestPayload, "scenario explanation");
        return result != null ? result : createFallbackScenarioResponse(requestPayload);
    }

    public Map<String, Object> trainMlModel(Map<String, Object> trainingPayload) {
        Map<String, Object> res = postWithRetry(aiServiceUrl + "/api/ml/train", trainingPayload, "ml train");
        if (res != null) return res;
        return Map.of("status", "AI_SERVICE_UNAVAILABLE", "is_production_ready", false);
    }

    public Map<String, Object> retrainMlModel(Map<String, Object> trainingPayload) {
        Map<String, Object> res = postWithRetry(aiServiceUrl + "/api/ml/retrain", trainingPayload, "ml retrain");
        if (res != null) return res;
        return Map.of("status", "AI_SERVICE_UNAVAILABLE", "is_production_ready", false);
    }

    public Map<String, Object> predictMlDelayRisk(Map<String, Object> featurePayload, long realSampleCount) {
        String endpoint = aiServiceUrl + "/api/ml/predict-delay-risk?real_sample_count=" + Math.max(0L, realSampleCount);
        Map<String, Object> res = postWithRetry(endpoint, featurePayload, "ml predict-delay-risk");
        if (res != null) return res;
        Map<String, Object> fallback = new HashMap<>();
        fallback.put("status", "NOT_READY");
        fallback.put("risk_level", "UNASSESSED");
        fallback.put("delay_risk_score", null);
        fallback.put("limitations", "AI/ML prediction service unavailable; deterministic CPM status preserved.");
        return fallback;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getMlMetrics() {
        try {
            HttpHeaders headers = new HttpHeaders();
            if (internalToken != null && !internalToken.isBlank()) {
                headers.set("X-AI-Internal-Token", internalToken);
            }
            ResponseEntity<Map> res = restTemplate.exchange(
                    aiServiceUrl + "/api/ml/metrics", HttpMethod.GET, new HttpEntity<>(headers), Map.class);
            if (res.getStatusCode().is2xxSuccessful() && res.getBody() != null) {
                return res.getBody();
            }
        } catch (Exception e) {
            log.warn("ML metrics check unavailable at {}: {}", aiServiceUrl, e.getMessage());
        }
        return Map.of("status", "AI_SERVICE_UNAVAILABLE");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> postWithRetry(String endpoint, Map<String, Object> requestPayload, String operation) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (internalToken != null && !internalToken.isBlank()) {
            headers.set("X-AI-Internal-Token", internalToken);
        }
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestPayload, headers);

        int attempts = Math.max(1, maxRetries + 1);
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                ResponseEntity<Map> response = restTemplate.postForEntity(endpoint, entity, Map.class);
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    return response.getBody();
                }
            } catch (HttpClientErrorException clientErr) {
                // Never retry 4xx validation or authorization failures
                log.warn("AI service rejected {} request with HTTP {}: {}", operation,
                        clientErr.getStatusCode(), clientErr.getMessage());
                return null;
            } catch (Exception e) {
                log.error("AI service {} request failed (attempt {}/{}): {}", operation, attempt, attempts, e.getMessage());
                if (attempt < attempts) {
                    try {
                        Thread.sleep(Math.min(500L, 100L * attempt));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return null;
                    }
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> createFallbackChatResponse(Map<String, Object> requestPayload) {
        Map<String, Object> fallback = new HashMap<>();
        Map<String, Object> ctx = (Map<String, Object>) requestPayload.get("projectContext");
        String projectName = ctx != null ? String.valueOf(ctx.getOrDefault("projectName", "Project")) : "Project";
        String status = ctx != null ? String.valueOf(ctx.getOrDefault("deadlineStatus", "ON_TRACK")) : "ON_TRACK";
        String forecast = ctx != null ? String.valueOf(ctx.getOrDefault("currentForecastCompletion", "N/A")) : "N/A";

        fallback.put("answer", "Here is the verified project status for **" + projectName
                + "** (Fallback mode): Current status is **" + status + "** with forecast completion on **"
                + forecast + "**. (AI Service is running in offline fallback mode).");
        fallback.put("citations", List.of("Local Java Project State"));
        fallback.put("relevantTaskIds", Collections.emptyList());
        fallback.put("hypothetical", false);
        fallback.put("status", "DEGRADED_FALLBACK");
        return fallback;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> createFallbackScenarioResponse(Map<String, Object> requestPayload) {
        Map<String, Object> fallback = new HashMap<>();
        Map<String, Object> sim = (Map<String, Object>) requestPayload.get("simulationResult");
        String orig = sim != null ? String.valueOf(sim.getOrDefault("originalForecast", "N/A")) : "N/A";
        String simForecast = sim != null ? String.valueOf(sim.getOrDefault("simulatedForecast", "N/A")) : "N/A";

        fallback.put("explanation", "Deterministic simulation: Original forecast " + orig + " shifts to " + simForecast + ".");
        fallback.put("impactSummary", "Calculated by Java scheduling engine.");
        fallback.put("risksAndAssumptions", List.of("Simulation is hypothetical; active schedule was not changed."));
        fallback.put("recommendedNextStep", "Review with project manager.");
        fallback.put("citations", List.of("Java SchedulingEngine Simulation"));
        fallback.put("status", "DEGRADED_FALLBACK");
        return fallback;
    }
}
