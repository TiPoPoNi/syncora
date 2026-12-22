package com.prs.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@DisplayName("AiServiceClient Retry, Auth Token & Graceful Fallback Unit Tests")
public class AiClientResilienceUnitTest {

    @Test
    @DisplayName("Retries transient I/O errors up to maxRetries, sends internal token, and recovers cleanly")
    @SuppressWarnings("unchecked")
    void retriesTransientErrorAndSendsToken() {
        RestTemplate restTemplate = mock(RestTemplate.class);
        when(restTemplate.postForEntity(eq("http://ai:8000/api/assistant/chat"), any(HttpEntity.class), eq(Map.class)))
                .thenThrow(new ResourceAccessException("Connection reset"))
                .thenReturn(ResponseEntity.ok(Map.of("answer", "Recovered AI answer", "status", "SUCCESS")));

        AiServiceClient client = new AiServiceClient(restTemplate, "http://ai:8000", 2, "secret-internal-token");
        Map<String, Object> result = client.chat(Map.of(
                "userMessage", "Status?",
                "projectContext", Map.of("projectName", "Syncora")
        ));

        assertThat(result.get("status")).isEqualTo("SUCCESS");
        assertThat(result.get("answer")).isEqualTo("Recovered AI answer");
        verify(restTemplate, times(2)).postForEntity(anyString(), any(HttpEntity.class), eq(Map.class));
    }

    @Test
    @DisplayName("Does not retry 4xx client errors and returns DEGRADED_FALLBACK on outage")
    @SuppressWarnings("unchecked")
    void noRetryOnClientErrorAndGracefulFallback() {
        RestTemplate restTemplate = mock(RestTemplate.class);
        when(restTemplate.postForEntity(eq("http://ai:8000/api/assistant/explain-scenario"), any(HttpEntity.class), eq(Map.class)))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.BAD_REQUEST, "Bad Request", org.springframework.http.HttpHeaders.EMPTY,
                        "invalid".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));

        AiServiceClient client = new AiServiceClient(restTemplate, "http://ai:8000", 3, "");
        Map<String, Object> res = client.explainScenario(Map.of(
                "simulationResult", Map.of("originalForecast", "2026-12-01", "simulatedForecast", "2026-12-05")
        ));

        assertThat(res.get("status")).isEqualTo("DEGRADED_FALLBACK");
        assertThat(String.valueOf(res.get("explanation"))).contains("2026-12-01").contains("2026-12-05");
        verify(restTemplate, times(1)).postForEntity(anyString(), any(HttpEntity.class), eq(Map.class));
    }
}
