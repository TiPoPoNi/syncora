package com.prs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prs.dto.AuthRequest;
import com.prs.dto.ProjectDto;
import com.prs.dto.RefreshTokenRequest;
import com.prs.dto.TaskAssignmentDto;
import com.prs.dto.TaskDto;
import com.prs.entity.AssignmentType;
import com.prs.entity.Priority;
import com.prs.entity.TaskStatus;
import com.prs.entity.Worker;
import com.prs.entity.WorkerStatus;
import com.prs.repository.UserRepository;
import com.prs.repository.WorkerRepository;
import com.prs.security.LoginRateLimitFilter;
import com.prs.security.ProdSecurityValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Production Security, Refresh Tokens, RBAC, Headers & Rate Limiting Tests")
public class ProductionSecurityAndRefreshTokenTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private LoginRateLimitFilter loginRateLimitFilter;
    @Autowired private WorkerRepository workerRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @BeforeEach
    void resetSeededCredentials() {
        for (String uname : new String[]{"admin", "manager", "worker"}) {
            userRepository.findByUsernameIgnoreCase(uname).ifPresent(u -> {
                u.setPassword(passwordEncoder.encode("admin"));
                u.setAccountStatus("ACTIVE");
                u.setFailedLoginAttempts(0);
                u.setLockedUntil(null);
                userRepository.save(u);
            });
        }
    }

    @AfterEach
    void cleanupRateLimiter() {
        loginRateLimitFilter.resetBuckets();
    }

    private JsonNode login(String username, String password) throws Exception {
        AuthRequest req = new AuthRequest();
        req.setUsername(username);
        req.setPassword(password);
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("Refresh token rotation, replay attack revocation, and explicit logout")
    void refreshRotationReuseDetectionAndLogout() throws Exception {
        JsonNode loginJson = login("admin", "admin");
        String accessToken = loginJson.get("token").asText();
        String refreshToken1 = loginJson.get("refreshToken").asText();
        assertThat(refreshToken1).isNotBlank();
        assertThat(loginJson.get("tokenType").asText()).isEqualTo("Bearer");

        // 1. Rotate refresh token
        RefreshTokenRequest refreshReq = new RefreshTokenRequest();
        refreshReq.setRefreshToken(refreshToken1);
        MvcResult refreshRes = mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(refreshReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();

        JsonNode refreshedJson = objectMapper.readTree(refreshRes.getResponse().getContentAsString());
        String refreshToken2 = refreshedJson.get("refreshToken").asText();
        assertThat(refreshToken2).isNotEqualTo(refreshToken1);

        // 2. Replaying the already-rotated token1 triggers 401 and revokes token2 as a precaution
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(refreshReq)))
                .andExpect(status().isUnauthorized());

        RefreshTokenRequest secondReq = new RefreshTokenRequest();
        secondReq.setRefreshToken(refreshToken2);
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(secondReq)))
                .andExpect(status().isUnauthorized());

        // 3. Explicit logout revokes active refresh token
        JsonNode freshLogin = login("manager", "admin");
        String managerRefresh = freshLogin.get("refreshToken").asText();
        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", managerRefresh))))
                .andExpect(status().isOk());

        RefreshTokenRequest afterLogout = new RefreshTokenRequest();
        afterLogout.setRefreshToken(managerRefresh);
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(afterLogout)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Invalid Bearer JWT returns 401 and security headers + restricted Actuator work")
    void invalidJwtAndActuatorAuthorizationAndHeaders() throws Exception {
        // Invalid JWT -> 401
        mockMvc.perform(get("/api/projects")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Public health probe -> 200 with security headers
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"));

        String workerJwt = login("worker", "admin").get("token").asText();
        String adminJwt = login("admin", "admin").get("token").asText();

        // Metrics restricted for WORKER/TEAM_MEMBER, allowed for ADMIN
        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + workerJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("RBAC blocks WORKER/TEAM_MEMBER project mutations and enforces task assignment ownership")
    void rbacAndProjectOwnershipAndTaskOwnership() throws Exception {
        String adminJwt = login("admin", "admin").get("token").asText();
        String workerJwt = login("worker", "admin").get("token").asText();
        String managerJwt = login("manager", "admin").get("token").asText();

        // Worker/Team Member cannot create projects
        ProjectDto workerProj = new ProjectDto();
        workerProj.setName("Unauthorized Worker Project");
        workerProj.setStartDate(LocalDate.now());
        workerProj.setDeadline(LocalDate.now().plusDays(10));
        mockMvc.perform(post("/api/projects")
                        .header("Authorization", "Bearer " + workerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(workerProj)))
                .andExpect(status().isForbidden());

        // Manager creates project owned by manager
        ProjectDto mgrProj = new ProjectDto();
        mgrProj.setName("RBAC Ownership Mission " + System.currentTimeMillis());
        mgrProj.setStartDate(LocalDate.now());
        mgrProj.setDeadline(LocalDate.now().plusDays(14));
        mgrProj.setPriority(Priority.HIGH);
        MvcResult projRes = mockMvc.perform(post("/api/projects")
                        .header("Authorization", "Bearer " + managerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mgrProj)))
                .andExpect(status().isOk())
                .andReturn();
        Long projId = objectMapper.readTree(projRes.getResponse().getContentAsString()).get("id").asLong();

        // Create unassigned task as manager
        TaskDto tDto = new TaskDto();
        tDto.setProjectId(projId);
        tDto.setName("Unassigned Security Task");
        tDto.setEstimatedDuration(2);
        tDto.setPriority(Priority.MEDIUM);
        MvcResult taskRes = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + managerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tDto)))
                .andExpect(status().isOk())
                .andReturn();
        Long taskId = objectMapper.readTree(taskRes.getResponse().getContentAsString()).get("id").asLong();

        // Worker CANNOT update task not assigned to them
        TaskDto updateAttempt = new TaskDto();
        updateAttempt.setStatus(TaskStatus.IN_PROGRESS);
        updateAttempt.setProgress(25);
        mockMvc.perform(put("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + workerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateAttempt)))
                .andExpect(status().isForbidden());

        // Assign task to worker's linked Worker record, then worker CAN update progress
        Worker workerProfile = workerRepository.findAll().stream()
                .filter(w -> w.getUser() != null && "worker".equalsIgnoreCase(w.getUser().getUsername()))
                .findFirst()
                .orElseGet(() -> workerRepository.findAll().stream().findFirst().orElseThrow());

        if (workerProfile.getUser() != null && "worker".equalsIgnoreCase(workerProfile.getUser().getUsername())) {
            workerProfile.setStatus(WorkerStatus.AVAILABLE);
            workerRepository.save(workerProfile);

            TaskAssignmentDto assign = new TaskAssignmentDto();
            assign.setAssignmentType(AssignmentType.WORKER);
            assign.setWorkerId(workerProfile.getId());
            assign.setAllocationPercentage(100);
            mockMvc.perform(post("/api/tasks/" + taskId + "/assignments")
                            .header("Authorization", "Bearer " + adminJwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(assign)))
                    .andExpect(status().isOk());

            mockMvc.perform(put("/api/tasks/" + taskId)
                            .header("Authorization", "Bearer " + workerJwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(updateAttempt)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        }

        // Cleanup created project
        mockMvc.perform(delete("/api/projects/" + projId)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Login rate limiter blocks brute force bursts with HTTP 429 and Retry-After")
    void loginRateLimitFilterEnforces429() throws Exception {
        LoginRateLimitFilter filter = new LoginRateLimitFilter();
        ReflectionTestUtils.setField(filter, "maxAttempts", 3);
        ReflectionTestUtils.setField(filter, "windowSeconds", 60L);

        for (int i = 0; i < 3; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
            req.setRemoteAddr("203.0.113.55");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertThat(res.getStatus()).isEqualTo(200);
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/auth/login");
        blockedReq.setRemoteAddr("203.0.113.55");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, new MockFilterChain());
        assertThat(blockedRes.getStatus()).isEqualTo(429);
        assertThat(blockedRes.getHeader("Retry-After")).isNotBlank();
    }

    @Test
    @DisplayName("ProdSecurityValidator rejects weak secrets, dev-mode, or H2 console and accepts strong keys")
    void prodSecurityValidatorGuardsStartup() {
        ProdSecurityValidator validator = new ProdSecurityValidator();
        ReflectionTestUtils.setField(validator, "jwtSecret", "secret");
        ReflectionTestUtils.setField(validator, "devMode", false);
        ReflectionTestUtils.setField(validator, "h2ConsoleEnabled", false);
        assertThrows(IllegalStateException.class, validator::validateProductionConfiguration);

        ReflectionTestUtils.setField(validator, "jwtSecret", "U3Ryb25nUHJvZHVjdGlvbkpXVFNlY3JldEtleVdpdGhBdExlYXN0MzJCeXRlc0VudHJvcHk=");
        ReflectionTestUtils.setField(validator, "devMode", true);
        assertThrows(IllegalStateException.class, validator::validateProductionConfiguration);

        ReflectionTestUtils.setField(validator, "devMode", false);
        ReflectionTestUtils.setField(validator, "h2ConsoleEnabled", true);
        assertThrows(IllegalStateException.class, validator::validateProductionConfiguration);

        ReflectionTestUtils.setField(validator, "h2ConsoleEnabled", false);
        validator.validateProductionConfiguration(); // Passes cleanly
    }
}
