package com.prs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.prs.dto.AuthRequest;
import com.prs.dto.ClientDto;
import com.prs.dto.TaskDto;
import com.prs.dto.VendorDto;
import com.prs.dto.WorkerDto;
import com.prs.entity.*;
import com.prs.integration.calendar.GoogleCalendarSyncProvider;
import com.prs.integration.calendar.OutlookCalendarSyncProvider;
import com.prs.repository.ProjectRepository;
import com.prs.scheduler.SchedulingEngine;
import com.prs.scheduler.WorkingDayCalculator;
import com.prs.security.RefreshTokenService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Additional Coverage: Workers, Vendors, Schedule Endpoints, NotFound 404 & Service Branches")
public class AdditionalCoverageIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private SchedulingEngine schedulingEngine;
    @Autowired private RefreshTokenService refreshTokenService;

    private String loginAdmin() throws Exception {
        AuthRequest auth = new AuthRequest();
        auth.setUsername("admin");
        auth.setPassword("admin");
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(auth)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    @Test
    @DisplayName("Health check & Worker/Vendor full CRUD & 404 NotFound handling")
    void workerVendorCrudHealthAnd404() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        String jwt = loginAdmin();

        // Missing entity returns structured 404 Not Found
        mockMvc.perform(get("/api/projects/999999")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        // Worker CRUD
        WorkerDto workerDto = new WorkerDto();
        workerDto.setName("Coverage Engineer");
        workerDto.setEmail("cov.eng@syncora.test");
        workerDto.setSkills("Java, Postgres, CI/CD");
        workerDto.setExperience(6);
        workerDto.setStatus(WorkerStatus.AVAILABLE);

        MvcResult createdWorkerRes = mockMvc.perform(post("/api/workers")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(workerDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Coverage Engineer"))
                .andReturn();
        Long workerId = objectMapper.readTree(createdWorkerRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get("/api/workers").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        mockMvc.perform(get("/api/workers/" + workerId).header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("cov.eng@syncora.test"));

        workerDto.setStatus(WorkerStatus.BUSY);
        mockMvc.perform(put("/api/workers/" + workerId)
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(workerDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BUSY"));

        mockMvc.perform(delete("/api/workers/" + workerId).header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());

        // Vendor CRUD
        VendorDto vendorDto = new VendorDto();
        vendorDto.setName("Coverage Vendor Corp");
        vendorDto.setCompany("CovPartner LLC");
        vendorDto.setEmail("vendor@covpartner.test");
        vendorDto.setPhone("+1-555-0199");
        vendorDto.setServices("Cloud Migration");
        vendorDto.setStatus("ACTIVE");

        MvcResult createdVendorRes = mockMvc.perform(post("/api/vendors")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(vendorDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Coverage Vendor Corp"))
                .andReturn();
        Long vendorId = objectMapper.readTree(createdVendorRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get("/api/vendors").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/vendors/" + vendorId).header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        vendorDto.setServices("Cloud & Security Audit");
        mockMvc.perform(put("/api/vendors/" + vendorId)
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(vendorDto)))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/vendors/" + vendorId).header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Schedule analysis, Gantt, conflicts, critical path, search sorting & AI health endpoints")
    void scheduleAnalysisGanttSearchAndSchedulingEdges() throws Exception {
        String jwt = loginAdmin();
        Project project = projectRepository.findAll().stream().findFirst().orElseThrow();
        Long pid = project.getId();

        mockMvc.perform(get("/api/projects/" + pid + "/schedule").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/" + pid + "/schedule-analysis").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.feasible").isBoolean());
        mockMvc.perform(get("/api/projects/" + pid + "/gantt").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks").isArray());
        mockMvc.perform(get("/api/projects/" + pid + "/critical-path").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/" + pid + "/conflicts").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/" + pid + "/delay-impact").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/" + pid + "/optimization/audit-logs").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());

        // Search sorting variants
        mockMvc.perform(get("/api/projects/search?sortBy=deadline&sortDir=desc&q=a")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/search?sortBy=priority&sortDir=asc")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/tasks/search?sortBy=plannedStartDate&sortDir=desc")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/tasks/search?sortBy=name&sortDir=asc")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());

        // Exercise FINISH_TO_FINISH and START_TO_FINISH modes directly
        Project p = new Project();
        p.setId(99L);
        p.setStartDate(LocalDate.of(2026, 11, 7)); // Saturday -> skips to Monday Nov 9
        Task t1 = new Task(); t1.setId(1L); t1.setName("Base"); t1.setEstimatedDuration(4); t1.setStartDate(LocalDate.of(2026, 11, 9));
        Task t2 = new Task(); t2.setId(2L); t2.setName("FF Follow"); t2.setEstimatedDuration(2);
        Task t3 = new Task(); t3.setId(3L); t3.setName("SF Follow"); t3.setEstimatedDuration(2);
        TaskDependency ff = new TaskDependency(); ff.setPredecessorTask(t1); ff.setSuccessorTask(t2); ff.setDependencyType(DependencyType.FINISH_TO_FINISH);
        TaskDependency sf = new TaskDependency(); sf.setPredecessorTask(t1); sf.setSuccessorTask(t3); sf.setDependencyType(DependencyType.START_TO_FINISH);
        schedulingEngine.calculateSchedule(p, List.of(t1, t2, t3), List.of(ff, sf));
        assertThat(t2.getPlannedFinishDate()).isAfterOrEqualTo(t1.getPlannedFinishDate());
        assertThat(t3.getPlannedFinishDate()).isAfterOrEqualTo(t1.getPlannedStartDate());

        // RefreshToken negative cases
        assertThrows(BadCredentialsException.class, () -> refreshTokenService.rotateRefreshToken("", "127.0.0.1"));
        assertThrows(BadCredentialsException.class, () -> refreshTokenService.rotateRefreshToken("nonexistent-token", "127.0.0.1"));
        refreshTokenService.revokeToken("nonexistent-token");
        refreshTokenService.revokeToken(null);

        // AI Assistant status/history, Analytics, Exports & Notifications endpoints
        mockMvc.perform(get("/api/projects/" + pid + "/assistant/status").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/" + pid + "/assistant/history").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/historical-outcomes").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/portfolio").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/" + pid + "/exports/tasks.csv").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/" + pid + "/exports/assignments.csv").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/" + pid + "/exports/delays.csv").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/projects/" + pid + "/calendar.ics").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/dashboard").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProjects").isNumber());
        mockMvc.perform(get("/api/organizations").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        mockMvc.perform(get("/api/integrations/calendars").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/integrations/calendars/GOOGLE_CALENDAR/status").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/projects/performance").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/projects/deadlines").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/notifications/read-all").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/health").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(get("/api/users/me/preferences").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/users/me/preferences/reset").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/clients").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());

        // Client CRUD + details + archive
        ClientDto clientDto = new ClientDto();
        clientDto.setName("Cov Client Partner");
        clientDto.setCompany("Cov Enterprises");
        clientDto.setEmail("cov.client@syncora.test");
        clientDto.setStatus("ACTIVE");
        MvcResult clientRes = mockMvc.perform(post("/api/clients")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(clientDto)))
                .andExpect(status().isOk())
                .andReturn();
        Long clientId = objectMapper.readTree(clientRes.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(get("/api/clients/" + clientId + "/details").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/clients/" + clientId + "/projects").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/clients/" + clientId + "/archive").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/clients/" + clientId).header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());

        // Portfolio Analytics endpoints + CSV exports
        mockMvc.perform(get("/api/analytics/projects/" + pid + "/performance").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/resources/utilization").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/vendors/performance").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/trends").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/export/csv?reportType=portfolio").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/export/csv?reportType=resources").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/export/csv?reportType=vendors").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());

        // Google & Outlook Calendar OAuth URL & guard tests
        GoogleCalendarSyncProvider googleProvider = new GoogleCalendarSyncProvider();
        org.springframework.test.util.ReflectionTestUtils.setField(
                googleProvider, "redirectUri", "http://localhost:8080/api/integrations/calendars/GOOGLE_CALENDAR/callback");
        assertThat(googleProvider.isConfigured()).isFalse();
        assertThat(googleProvider.buildAuthorizationUrl("st")).isNull();
        assertThrows(IllegalStateException.class, () -> googleProvider.exchangeCodeForTokens("code", null));
        googleProvider.setCredentials("cid", "csec");
        assertThat(googleProvider.buildAuthorizationUrl("abc")).contains("accounts.google.com").contains("abc");

        OutlookCalendarSyncProvider outlookProvider = new OutlookCalendarSyncProvider();
        org.springframework.test.util.ReflectionTestUtils.setField(
                outlookProvider, "redirectUri", "http://localhost:8080/api/integrations/calendars/OUTLOOK_CALENDAR/callback");
        assertThat(outlookProvider.isConfigured()).isFalse();
        assertThat(outlookProvider.buildAuthorizationUrl("st")).isNull();
        assertThrows(IllegalStateException.class, () -> outlookProvider.exchangeCodeForTokens("code", null));
        outlookProvider.setCredentials("oid", "osec");
        assertThat(outlookProvider.buildAuthorizationUrl("xyz")).contains("login.microsoftonline.com").contains("xyz");

        // WorkingDayCalculator weekend & negative edge cases
        WorkingDayCalculator wdc = new WorkingDayCalculator();
        assertThat(wdc.calculateWorkingDaysBetween(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 6))).isEqualTo(4);
        assertThat(wdc.calculateWorkingDaysBetween(LocalDate.of(2026, 11, 6), LocalDate.of(2026, 11, 2))).isEqualTo(-4);
        assertThat(wdc.isWorkingDay(LocalDate.of(2026, 11, 7))).isFalse();
    }
}
