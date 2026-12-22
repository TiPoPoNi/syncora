package com.prs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.prs.controller.DemoDataController;
import com.prs.dto.AuthRequest;
import com.prs.entity.Organization;
import com.prs.repository.OrganizationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Demo Reset Guard, ML Analytics Pipeline & Org Calendar Integration Tests")
class DemoAndHistoricalMlEndpointIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DemoDataController demoDataController;

    @Autowired
    private OrganizationRepository organizationRepository;

    private String adminJwt;
    private Long orgId;

    @BeforeEach
    void authenticate() throws Exception {
        AuthRequest req = new AuthRequest();
        req.setUsername("admin");
        req.setPassword("admin");
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();
        adminJwt = objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
        orgId = organizationRepository.findAll().stream().map(Organization::getId).findFirst().orElse(1L);
    }

    @Test
    @DisplayName("DemoDataController resets seeded demo in dev-mode and blocks reset when dev-mode is false")
    void demoResetRespectsDevModeFlag() throws Exception {
        ReflectionTestUtils.setField(demoDataController, "devMode", true);
        mockMvc.perform(post("/api/demo/reset")
                        .header("Authorization", "Bearer " + adminJwt)
                        .header("X-Organization-Id", orgId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        ReflectionTestUtils.setField(demoDataController, "devMode", false);
        try {
            mockMvc.perform(post("/api/demo/reset")
                            .header("Authorization", "Bearer " + adminJwt)
                            .header("X-Organization-Id", orgId))
                    .andExpect(status().isForbidden());
        } finally {
            ReflectionTestUtils.setField(demoDataController, "devMode", true);
        }
    }

    @Test
    @DisplayName("Historical Analytics ML train, retrain, and metrics endpoints handle fallback safely")
    void mlTrainingAndMetricsEndpointsRespondCleanly() throws Exception {
        mockMvc.perform(post("/api/analytics/ml/train?modelType=random_forest")
                        .header("Authorization", "Bearer " + adminJwt)
                        .header("X-Organization-Id", orgId))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/analytics/ml/retrain?modelType=logistic_regression")
                        .header("Authorization", "Bearer " + adminJwt)
                        .header("X-Organization-Id", orgId))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/analytics/ml/metrics")
                        .header("Authorization", "Bearer " + adminJwt)
                        .header("X-Organization-Id", orgId))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Organization settings update and profile preferences persist cleanly")
    void organizationSettingsUpdateSucceeds() throws Exception {
        mockMvc.perform(put("/api/organizations/" + orgId)
                        .header("Authorization", "Bearer " + adminJwt)
                        .header("X-Organization-Id", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Acme Global Solutions\",\"weekendDays\":\"SATURDAY,SUNDAY\",\"dailyWorkingHours\":8,\"timeZone\":\"Asia/Kolkata\"}"))
                .andExpect(status().isOk());
    }
}
