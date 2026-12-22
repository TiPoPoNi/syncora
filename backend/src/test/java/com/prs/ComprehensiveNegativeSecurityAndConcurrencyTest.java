package com.prs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prs.dto.AuthRequest;
import com.prs.dto.ChangePasswordRequest;
import com.prs.dto.InviteMemberRequest;
import com.prs.dto.ProjectDto;
import com.prs.entity.Organization;
import com.prs.entity.OrganizationMembership;
import com.prs.entity.Priority;
import com.prs.entity.Role;
import com.prs.entity.User;
import com.prs.integration.apikey.ApiKeyService;
import com.prs.integration.dto.ApiKeyResponse;
import com.prs.integration.dto.CreateApiKeyRequest;
import com.prs.repository.OrganizationMembershipRepository;
import com.prs.repository.OrganizationRepository;
import com.prs.repository.UserRepository;
import com.prs.security.JwtUtil;
import com.prs.security.LoginRateLimitFilter;
import com.prs.security.RefreshTokenService;
import com.prs.service.OrganizationService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Phase 01 Defense-in-Depth: API Key Scopes, Session Invalidation, RBAC & Concurrency Tests")
public class ComprehensiveNegativeSecurityAndConcurrencyTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private OrganizationMembershipRepository membershipRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ApiKeyService apiKeyService;
    @Autowired private RefreshTokenService refreshTokenService;
    @Autowired private LoginRateLimitFilter loginRateLimitFilter;
    @Autowired private OrganizationService organizationService;
    @Autowired private JwtUtil jwtUtil;

    private Organization acmeOrg;
    private User adminUser;
    private String adminJwt;

    @BeforeEach
    void setup() throws Exception {
        loginRateLimitFilter.resetBuckets();
        for (String uname : new String[]{"admin", "manager", "worker", "client", "vendor"}) {
            userRepository.findByUsernameIgnoreCase(uname).ifPresent(u -> {
                u.setPassword(passwordEncoder.encode("admin"));
                u.setAccountStatus("ACTIVE");
                u.setFailedLoginAttempts(0);
                u.setLockedUntil(null);
                userRepository.save(u);
            });
        }
        acmeOrg = organizationRepository.findBySlug("acme-global")
                .orElseGet(() -> organizationRepository.findAll().stream().findFirst().orElseThrow());
        adminUser = userRepository.findByUsername("admin").orElseThrow();
        adminJwt = login("admin", "admin").get("token").asText();
    }

    @AfterEach
    void cleanup() {
        ReflectionTestUtils.setField(organizationService, "devMode", true);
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
    @DisplayName("API Keys: projects:read key cannot write projects, budgets, tasks, or manage keys (403)")
    void apiKeyStrictScopeEnforcement() throws Exception {
        ApiKeyResponse readOnlyKey = apiKeyService.createApiKey(
                acmeOrg.getId(),
                adminUser.getId(),
                CreateApiKeyRequest.builder()
                        .name("ReadOnly CI Key " + System.currentTimeMillis())
                        .scopes(List.of("projects:read"))
                        .build()
        );

        // Read allowed
        mockMvc.perform(get("/api/projects")
                        .header("X-API-Key", readOnlyKey.getRawKey()))
                .andExpect(status().isOk());

        // Write & privilege escalation MUST return 403 Forbidden
        ProjectDto p = new ProjectDto();
        p.setName("Scoped Rejection Project");
        p.setStartDate(LocalDate.now());
        p.setDeadline(LocalDate.now().plusDays(7));
        p.setPriority(Priority.HIGH);

        mockMvc.perform(post("/api/projects")
                        .header("X-API-Key", readOnlyKey.getRawKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(p)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/integrations/api-keys")
                        .header("X-API-Key", readOnlyKey.getRawKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Escalation"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/projects/1/budget")
                        .header("X-API-Key", readOnlyKey.getRawKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("initialBudget", 1000))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Password change immediately invalidates prior access JWT via tokenVersion and revokes refresh tokens")
    void passwordChangeInvalidatesPriorJwtAndRefreshTokens() throws Exception {
        User tempUser = new User();
        String uname = "sec_session_" + System.currentTimeMillis();
        tempUser.setUsername(uname);
        tempUser.setEmail(uname + "@syncora.test");
        tempUser.setPassword(passwordEncoder.encode("InitialPass1234!"));
        tempUser.setRole(Role.PROJECT_MANAGER);
        tempUser.setAccountStatus("ACTIVE");
        tempUser.setTokenVersion(0);
        tempUser = userRepository.save(tempUser);

        OrganizationMembership mem = new OrganizationMembership();
        mem.setUser(tempUser);
        mem.setOrganization(acmeOrg);
        mem.setRole("PROJECT_MANAGER");
        mem.setStatus("ACTIVE");
        mem.setInvitationStatus("ACCEPTED");
        membershipRepository.save(mem);

        JsonNode session = login(uname, "InitialPass1234!");
        String oldJwt = session.get("token").asText();
        String oldRefresh = session.get("refreshToken").asText();

        mockMvc.perform(get("/api/projects").header("Authorization", "Bearer " + oldJwt))
                .andExpect(status().isOk());

        ChangePasswordRequest changeReq = new ChangePasswordRequest();
        changeReq.setCurrentPassword("InitialPass1234!");
        changeReq.setNewPassword("UpdatedPass5678!");
        changeReq.setConfirmPassword("UpdatedPass5678!");

        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + oldJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(changeReq)))
                .andExpect(status().isOk());

        // Old JWT MUST now be rejected with 401
        mockMvc.perform(get("/api/projects").header("Authorization", "Bearer " + oldJwt))
                .andExpect(status().isUnauthorized());

        // Old refresh token MUST be revoked
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", oldRefresh))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Wrong token typ claim and expired tokens return 401")
    void expiredAndWrongTypJwtRejected() throws Exception {
        String secret = "c3luY29yYS10ZXN0LWp3dC1zZWNyZXQta2V5LTI1Ni1iaXQtZW50cm9weS10ZXN0aW5n";
        var key = Keys.hmacShaKeyFor(io.jsonwebtoken.io.Decoders.BASE64.decode(secret));

        String wrongTypToken = Jwts.builder()
                .setClaims(Map.of("typ", "refresh"))
                .setSubject("admin")
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();

        String expiredToken = Jwts.builder()
                .setClaims(Map.of("typ", "access"))
                .setSubject("admin")
                .setIssuedAt(new Date(System.currentTimeMillis() - 120_000))
                .setExpiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();

        mockMvc.perform(get("/api/projects").header("Authorization", "Bearer " + wrongTypToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/projects").header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Invitation link masked when devMode=false and negative RBAC enforced on sensitive endpoints")
    void negativeRbacAndInviteMaskingInProd() throws Exception {
        String workerJwt = login("worker", "admin").get("token").asText();
        String clientJwt = login("client", "admin").get("token").asText();

        // Worker / Client cannot create quotations, POs, deliverables, webhooks, or API keys
        mockMvc.perform(post("/api/projects/1/purchase-orders")
                        .header("Authorization", "Bearer " + workerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("poReference", "PO-X"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/integrations/api-keys")
                        .header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "ClientKey"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/projects/1/deliverables")
                        .header("Authorization", "Bearer " + clientJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Unauth Deliverable"))))
                .andExpect(status().isForbidden());

        // Invite masking when devMode=false
        ReflectionTestUtils.setField(organizationService, "devMode", false);
        var dto = organizationService.inviteMember(
                acmeOrg.getId(),
                InviteMemberRequest.builder()
                        .email("prod.masked." + System.currentTimeMillis() + "@syncora.test")
                        .fullName("Masked Invite")
                        .role("WORKER")
                        .build(),
                "admin");
        assertThat(dto.getActivationLink()).isNull();
    }

    @Test
    @DisplayName("Concurrent refresh requests serialize cleanly via pessimistic locking")
    void concurrentRefreshSerialization() throws Exception {
        String rawRefresh = refreshTokenService.issueRefreshToken(adminUser, acmeOrg.getId(), "127.0.0.1");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch gate = new CountDownLatch(1);
        Callable<Integer> attempt = () -> {
            gate.await(5, TimeUnit.SECONDS);
            try {
                refreshTokenService.rotateRefreshToken(rawRefresh, "127.0.0.1");
                return 200;
            } catch (Exception e) {
                return 401;
            }
        };

        Future<Integer> f1 = pool.submit(attempt);
        Future<Integer> f2 = pool.submit(attempt);
        gate.countDown();
        List<Integer> outcomes = List.of(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS));
        pool.shutdown();

        assertThat(outcomes).containsExactlyInAnyOrder(200, 401);
    }
}
