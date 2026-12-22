package com.prs;

import com.prs.entity.Organization;
import com.prs.entity.OrganizationHoliday;
import com.prs.integration.calendar.GoogleCalendarSyncProvider;
import com.prs.integration.calendar.OutlookCalendarSyncProvider;
import com.prs.integration.dto.CalendarEventDto;
import com.prs.repository.OrganizationRepository;
import com.prs.scheduler.WorkCalendarConfig;
import com.prs.scheduler.WorkingDayCalculator;
import com.prs.tenant.TenantAccessDeniedException;
import com.prs.tenant.TenantAuthorizationHelper;
import com.prs.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("WorkingDayCalculator, TenantAuthorizationHelper & Calendar OAuth Provider Unit Tests")
class WorkingAndTenantCoverageUnitTest {

    @AfterEach
    void cleanContext() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("WorkingDayCalculator handles custom weekends, holidays, leave dates, negative offsets, and capacity math")
    void workingDayCalculatorEdgeCases() {
        WorkingDayCalculator calc = new WorkingDayCalculator();

        Organization org = new Organization();
        org.setId(9L);
        org.setWeekendDays("FRIDAY,SATURDAY,INVALID_TOKEN");
        org.setDailyWorkingHours(10);
        org.setTimeZone("Asia/Kolkata");

        OrganizationHoliday holiday = new OrganizationHoliday();
        holiday.setHolidayDate(LocalDate.of(2026, 12, 7)); // Monday holiday
        holiday.setName("Founders Day");

        WorkCalendarConfig config = calc.fromOrganization(org, List.of(holiday), List.of(LocalDate.of(2026, 12, 8)));
        assertThat(config.getWeekendDays()).containsExactlyInAnyOrder(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY);
        assertThat(calc.isWorkingDay(LocalDate.of(2026, 12, 4), config)).isFalse(); // Friday
        assertThat(calc.isWorkingDay(LocalDate.of(2026, 12, 6), config)).isTrue();  // Sunday working!
        assertThat(calc.isWorkingDay(LocalDate.of(2026, 12, 7), config)).isFalse(); // Holiday
        assertThat(calc.isWorkingDay(LocalDate.of(2026, 12, 8), config)).isFalse(); // Worker blocked date

        assertThat(calc.getEffectiveStartDate(LocalDate.of(2026, 12, 4), config))
                .isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(calc.getPreviousWorkingDay(LocalDate.of(2026, 12, 9), config))
                .isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(calc.addWorkingDays(LocalDate.of(2026, 12, 9), -1, config))
                .isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(calc.calculateWorkingDaysBetween(LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 6), config))
                .isEqualTo(-1);
        assertThat(calc.calculateDailyAllocatedHours(50, config)).isEqualTo(5.0);
        assertThat(calc.calculateFinishDate(LocalDate.of(2026, 12, 6), 0, config))
                .isEqualTo(LocalDate.of(2026, 12, 6));

        assertThatThrownBy(() -> calc.calculateFinishDate(LocalDate.of(2026, 12, 6), -2, config))
                .isInstanceOf(IllegalArgumentException.class);

        WorkCalendarConfig noWorkingDays = WorkCalendarConfig.builder()
                .weekendDays(EnumSet.allOf(DayOfWeek.class))
                .build();
        assertThatThrownBy(() -> calc.getNextWorkingDay(LocalDate.of(2026, 12, 6), noWorkingDays))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> calc.getPreviousWorkingDay(LocalDate.of(2026, 12, 6), noWorkingDays))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("TenantAuthorizationHelper fails closed for ordinary users and permits scoped or global admin contexts")
    void tenantAuthorizationHelperBoundaries() {
        OrganizationRepository orgRepo = Mockito.mock(OrganizationRepository.class);
        TenantAuthorizationHelper helper = new TenantAuthorizationHelper(orgRepo);

        Organization org1 = new Organization();
        org1.setId(1L);
        Organization org2 = new Organization();
        org2.setId(2L);

        // Unauthenticated background context -> empty tenant scope
        assertThat(helper.resolveAuthorizedTenantId()).isEmpty();

        // Ordinary user without tenant -> throws TenantAccessDeniedException
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("worker", "x", List.of(new SimpleGrantedAuthority("ROLE_WORKER"))));
        assertThatThrownBy(helper::resolveAuthorizedTenantId).isInstanceOf(TenantAccessDeniedException.class);
        assertThatThrownBy(helper::requireActiveOrganization).isInstanceOf(TenantAccessDeniedException.class);
        assertThatThrownBy(() -> helper.assertEntityBelongsToActiveTenant(org1, "Project"))
                .isInstanceOf(TenantAccessDeniedException.class);

        // Global ADMIN without header -> unrestricted Optional.empty() + fallback org
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "x", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        Mockito.when(orgRepo.findAll()).thenReturn(List.of(org1));
        assertThat(helper.resolveAuthorizedTenantId()).isEmpty();
        assertThat(helper.requireActiveOrganization()).isEqualTo(org1);
        helper.assertEntityBelongsToActiveTenant(org2, "Project");

        // Active tenant set -> strict entity match required
        TenantContext.setTenantId(1L);
        Mockito.when(orgRepo.findById(1L)).thenReturn(Optional.of(org1));
        assertThat(helper.resolveAuthorizedTenantId()).contains(1L);
        helper.assertEntityBelongsToActiveTenant(org1, "Project");
        assertThatThrownBy(() -> helper.assertEntityBelongsToActiveTenant(org2, "Project"))
                .isInstanceOf(TenantAccessDeniedException.class);
    }

    @Test
    @DisplayName("Google and Outlook Calendar providers execute OAuth URL, exchange, refresh, revoke, and event REST calls")
    void calendarOAuthProvidersCoveredCleanly() {
        GoogleCalendarSyncProvider google = new GoogleCalendarSyncProvider();
        assertThat(google.buildAuthorizationUrl("st")).isNull();
        assertThatThrownBy(() -> google.exchangeCodeForTokens("code", null))
                .isInstanceOf(IllegalStateException.class);

        google.setCredentials("g-client-id", "g-client-secret");
        ReflectionTestUtils.setField(google, "redirectUri", "http://localhost:8080/api/integrations/calendars/GOOGLE_CALENDAR/callback");
        assertThat(google.buildAuthorizationUrl("state-1")).contains("accounts.google.com").contains("g-client-id");

        RestTemplate googleRest = new RestTemplate();
        ReflectionTestUtils.setField(google, "restTemplate", googleRest);
        MockRestServiceServer googleServer = MockRestServiceServer.bindTo(googleRest).build();

        googleServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"ga-1\",\"refresh_token\":\"gr-1\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        googleServer.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"ga-2\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        googleServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"id\":\"g-evt-99\"}", MediaType.APPLICATION_JSON));
        googleServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events/g-evt-99"))
                .andExpect(method(HttpMethod.PUT))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        googleServer.expect(requestTo("https://www.googleapis.com/calendar/v3/calendars/primary/events/g-evt-99"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withSuccess());
        googleServer.expect(requestTo("https://oauth2.googleapis.com/revoke?token=ga-2"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess());

        CalendarEventDto dto = CalendarEventDto.builder()
                .title("Deploy Gate").description("Verify").startDate(LocalDate.of(2026, 12, 1)).endDate(LocalDate.of(2026, 12, 2))
                .build();
        var gTokens = google.exchangeCodeForTokens("auth-code", null);
        assertThat(gTokens.getAccessToken()).isEqualTo("ga-1");
        var gRefreshed = google.refreshAccessToken("gr-1");
        assertThat(gRefreshed.getAccessToken()).isEqualTo("ga-2");
        assertThat(google.createEvent("ga-2", "primary", dto)).isEqualTo("g-evt-99");
        google.updateEvent("ga-2", "primary", "g-evt-99", dto);
        google.deleteEvent("ga-2", "primary", "g-evt-99");
        google.revokeToken("ga-2");
        googleServer.verify();

        // Outlook provider (mock tokens + real Graph REST server doubles)
        OutlookCalendarSyncProvider outlook = new OutlookCalendarSyncProvider();
        assertThat(outlook.buildAuthorizationUrl("st")).isNull();
        outlook.setCredentials("ms-id", "ms-secret");
        ReflectionTestUtils.setField(outlook, "redirectUri", "http://localhost:8080/api/integrations/calendars/OUTLOOK_CALENDAR/callback");
        assertThat(outlook.buildAuthorizationUrl("state-2")).contains("login.microsoftonline.com").contains("ms-id");
        assertThat(outlook.refreshAccessToken("mock_rt").getAccessToken()).startsWith("mock_ms_refreshed_");
        assertThat(outlook.createEvent("mock_at", "primary", dto)).startsWith("ms-evt-");
        outlook.updateEvent("mock_at", "primary", "ms-evt-1", dto);
        outlook.deleteEvent("mock_at", "primary", "ms-evt-1");
        assertThatThrownBy(() -> outlook.createEvent("", "primary", dto)).isInstanceOf(IllegalArgumentException.class);

        RestTemplate msRest = new RestTemplate();
        ReflectionTestUtils.setField(outlook, "restTemplate", msRest);
        MockRestServiceServer msServer = MockRestServiceServer.bindTo(msRest).build();
        msServer.expect(requestTo("https://login.microsoftonline.com/common/oauth2/v2.0/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"ms-live-1\",\"refresh_token\":\"ms-rt-1\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        msServer.expect(requestTo("https://login.microsoftonline.com/common/oauth2/v2.0/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"ms-live-2\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        msServer.expect(requestTo("https://graph.microsoft.com/v1.0/me/events"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"id\":\"ms-evt-99\"}", MediaType.APPLICATION_JSON));
        msServer.expect(requestTo("https://graph.microsoft.com/v1.0/me/events/ms-evt-99"))
                .andExpect(method(HttpMethod.PATCH))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        msServer.expect(requestTo("https://graph.microsoft.com/v1.0/me/events/ms-evt-99"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withSuccess());

        assertThat(outlook.exchangeCodeForTokens("ms-code", null).getAccessToken()).isEqualTo("ms-live-1");
        assertThat(outlook.refreshAccessToken("ms-rt-1").getAccessToken()).isEqualTo("ms-live-2");
        assertThat(outlook.createEvent("ms-live-2", "primary", dto)).isEqualTo("ms-evt-99");
        outlook.updateEvent("ms-live-2", "primary", "ms-evt-99", dto);
        outlook.deleteEvent("ms-live-2", "primary", "ms-evt-99");
        msServer.verify();
    }
}
