package com.prs;

import com.prs.ai.AiServiceClient;
import com.prs.cpm.CriticalPathResult;
import com.prs.cpm.CriticalPathService;
import com.prs.dto.*;
import com.prs.entity.*;
import com.prs.integration.calendar.CalendarSyncService;
import com.prs.integration.dto.ConnectCalendarRequest;
import com.prs.optimization.OptimizationCandidate;
import com.prs.optimization.ScheduleOptimizationService;
import com.prs.repository.*;
import com.prs.scheduler.ConflictDetector;
import com.prs.scheduler.ResourceConflict;
import com.prs.scheduler.SchedulingEngine;
import com.prs.scheduler.WorkCalendarConfig;
import com.prs.scheduler.WorkingDayCalculator;
import com.prs.service.EmailService;
import com.prs.service.HistoricalAnalyticsService;
import com.prs.service.NotificationService;
import com.prs.service.ProjectCostManagementService;
import com.prs.tenant.TenantContext;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Phase 02-05 Verification: Edge Cases, Financial Guards, Mail/Calendar, ML & Scale Benchmarks")
public class SchedulingEdgeCasesAndBenchmarkTest {

    @Autowired private SchedulingEngine schedulingEngine;
    @Autowired private CriticalPathService criticalPathService;
    @Autowired private ConflictDetector conflictDetector;
    @Autowired private WorkingDayCalculator workingDayCalculator;
    @Autowired private ScheduleOptimizationService optimizationService;
    @Autowired private ProjectCostManagementService costService;
    @Autowired private NotificationService notificationService;
    @Autowired private UserPreferenceRepository userPreferenceRepository;
    @Autowired private CalendarSyncService calendarSyncService;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private TaskDependencyRepository dependencyRepository;
    @Autowired private WorkerRepository workerRepository;
    @Autowired private VendorRepository vendorRepository;
    @Autowired private TaskAssignmentRepository assignmentRepository;
    @Autowired private OptimizationRunRepository optimizationRunRepository;
    @Autowired private ScheduleAlternativeRepository scheduleAlternativeRepository;
    @Autowired private OptimizationRecommendationRepository recommendationRepository;
    @Autowired private UserRepository userRepository;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("Edge Cases: empty, single-task, zero-day milestone, multiple critical paths & holiday calendar")
    void schedulingCpmHolidayAndMilestoneEdgeCases() {
        LocalDate start = LocalDate.of(2026, 11, 2); // Monday

        // Empty project
        CriticalPathResult empty = criticalPathService.calculate(start, List.of(), List.of());
        assertThat(empty.getMinimumDurationWorkingDays()).isZero();
        assertThat(empty.getTaskResults()).isEmpty();

        // Single zero-day milestone + holiday config
        Task milestone = new Task();
        milestone.setId(901L);
        milestone.setName("Contract Kickoff");
        milestone.setEstimatedDuration(0);

        WorkCalendarConfig holidayCal = WorkCalendarConfig.builder()
                .weekendDays(EnumSet.of(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY))
                .holidays(Set.of(LocalDate.of(2026, 11, 2))) // Mon Nov 2 is holiday -> effective start Tue Nov 3
                .dailyWorkingHours(8)
                .build();

        CriticalPathResult milestoneRes = criticalPathService.calculate(start, List.of(milestone), List.of(), holidayCal);
        assertThat(milestoneRes.getProjectStartDate()).isEqualTo(LocalDate.of(2026, 11, 3));
        assertThat(milestoneRes.getMinimumDurationWorkingDays()).isZero();

        // Disconnected graph + multiple equal critical paths (A1->B1 and A2->B2 both duration 6)
        Task a1 = makeTask(1L, "Stream A1", 3);
        Task b1 = makeTask(2L, "Stream B1", 3);
        Task a2 = makeTask(3L, "Stream A2", 4);
        Task b2 = makeTask(4L, "Stream B2", 2);
        Task iso = makeTask(5L, "Independent Doc", 2);

        List<TaskDependency> deps = List.of(fs(10L, a1, b1), fs(11L, a2, b2));
        CriticalPathResult multi = criticalPathService.calculate(start, List.of(a1, b1, a2, b2, iso), deps);
        assertThat(multi.getMinimumDurationWorkingDays()).isEqualTo(6);
        assertThat(multi.getAllCriticalPaths()).hasSize(2);
        assertThat(multi.getCriticalTaskIds()).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
    }

    @Test
    @DisplayName("Duplicate task names and duplicate worker names do not collide in ConflictDetector")
    void duplicateTaskNamesHandledByStableIds() {
        Worker w = new Worker();
        w.setId(501L);
        w.setName("Alex Smith");
        w.setStatus(WorkerStatus.AVAILABLE);
        w.setDailyCapacity(8);

        Project p1 = new Project();
        p1.setId(11L);
        Project p2 = new Project();
        p2.setId(12L);

        Task t1 = makeTask(1001L, "QA Signoff", 3);
        t1.setProject(p1);
        t1.setPlannedStartDate(LocalDate.of(2026, 11, 9));
        t1.setPlannedFinishDate(LocalDate.of(2026, 11, 11));

        Task t2 = makeTask(1002L, "QA Signoff", 3); // Exact duplicate name!
        t2.setProject(p2);
        t2.setPlannedStartDate(LocalDate.of(2026, 11, 10));
        t2.setPlannedFinishDate(LocalDate.of(2026, 11, 12));

        TaskAssignment a1 = new TaskAssignment();
        a1.setId(1L);
        a1.setTask(t1);
        a1.setWorker(w);
        a1.setAssignmentType(AssignmentType.WORKER);
        a1.setAllocationPercentage(60);

        TaskAssignment a2 = new TaskAssignment();
        a2.setId(2L);
        a2.setTask(t2);
        a2.setWorker(w);
        a2.setAssignmentType(AssignmentType.WORKER);
        a2.setAllocationPercentage(60);

        List<ResourceConflict> conflicts = conflictDetector.detectConflicts(List.of(t1, t2), List.of(a1, a2));
        assertThat(conflicts).hasSize(1);
        assertThat(conflicts.get(0).getTaskId1()).isEqualTo(1001L);
        assertThat(conflicts.get(0).getTaskId2()).isEqualTo(1002L);
        assertThat(conflicts.get(0).getWorkerId()).isEqualTo(501L);
        assertThat(conflicts.get(0).getTotalAllocationPercentage()).isEqualTo(120);
        assertThat(conflicts.get(0).getOverlapHoursPerDay()).isEqualTo(9.6);
    }

    @Test
    @Transactional
    @DisplayName("Optimizer applyRecommendation persists and applies vendor substitution and start-date shift")
    void applyRecommendationAppliesVendorAndDateChanges() {
        Organization org = organizationRepository.findAll().stream().findFirst().orElseThrow();
        TenantContext.setOrganization(org);

        Project p = new Project();
        p.setName("Optimizer Apply Verification " + System.currentTimeMillis());
        p.setStartDate(LocalDate.of(2026, 11, 2));
        p.setDeadline(LocalDate.of(2026, 11, 20));
        p.setOrganization(org);
        p = projectRepository.save(p);

        Task t = new Task();
        t.setProject(p);
        t.setName("Cloud Infrastructure Setup");
        t.setEstimatedDuration(3);
        t.setStartDate(LocalDate.of(2026, 11, 2));
        t.setPlannedStartDate(LocalDate.of(2026, 11, 2));
        t.setPlannedFinishDate(LocalDate.of(2026, 11, 4));
        t = taskRepository.save(t);

        Vendor v = new Vendor();
        v.setName("CloudPartner Vendor");
        v.setCompany("CloudPartner LLC");
        v.setStatus("ACTIVE");
        v.setServices("Cloud Infrastructure");
        v.setOrganization(org);
        v = vendorRepository.save(v);

        OptimizationRun run = new OptimizationRun();
        run.setProject(p);
        run.setInitiatedBy("admin");
        run.setSelectedObjective("MINIMUM_COST");
        run.setStatus("COMPLETED");
        run = optimizationRunRepository.save(run);

        ScheduleAlternative alt = new ScheduleAlternative();
        alt.setOptimizationRun(run);
        alt.setAlternativeRank(1);
        alt.setTitle("Substitute vendor and shift start");
        alt.setSummary("Vendor offload + 2-day start shift");
        alt.setProposedReassignments("{}");
        alt.setProposedVendorSubstitutions("{\"" + t.getId() + "\":" + v.getId() + "}");
        alt.setProposedScheduleChanges("{\"" + t.getId() + "\":\"2026-11-05\"}");
        alt.setProjectCompletionForecast(LocalDate.of(2026, 11, 9));
        alt.setDeadlineStatus("ON_TRACK");
        alt.setObjectiveScore(88.5);
        alt = scheduleAlternativeRepository.save(alt);

        OptimizationRecommendation rec = new OptimizationRecommendation();
        rec.setProject(p);
        rec.setOptimizationRun(run);
        rec.setScheduleAlternative(alt);
        rec.setCategory(RecommendationCategory.VENDOR_SUBSTITUTION);
        rec.setSummary(alt.getTitle());
        rec.setExplanation("Test apply vendor + schedule shift");
        rec.setEstimatedImpact("0 remaining conflicts; vendor offloaded and start shifted");
        rec.setStatus(RecommendationStatus.APPROVED);
        rec = recommendationRepository.save(rec);

        OptimizationRecommendationDto applied = optimizationService.applyRecommendation(rec.getId(), "admin");
        assertThat(applied.getStatus()).isEqualTo(RecommendationStatus.APPLIED);

        Task refreshed = taskRepository.findById(t.getId()).orElseThrow();
        assertThat(refreshed.getPlannedStartDate()).isEqualTo(LocalDate.of(2026, 11, 5));

        List<TaskAssignment> assigns = assignmentRepository.findByTaskId(t.getId());
        assertThat(assigns).hasSize(1);
        assertThat(assigns.get(0).getAssignmentType()).isEqualTo(AssignmentType.VENDOR);
        assertThat(assigns.get(0).getVendor().getId()).isEqualTo(v.getId());
    }

    @Test
    @Transactional
    @DisplayName("Financial guards: single currency, over-delivery block, duplicate delivery ref, & unified preferences")
    void financialGuardsAndUnifiedPreferencesVerified() {
        Organization org = organizationRepository.findAll().stream().findFirst().orElseThrow();
        TenantContext.setOrganization(org);

        Project p = new Project();
        p.setName("Cost Policy Project " + System.currentTimeMillis());
        p.setOrganization(org);
        p.setStartDate(LocalDate.now());
        p.setDeadline(LocalDate.now().plusDays(15));
        p = projectRepository.save(p);

        Vendor v = new Vendor();
        v.setName("Cost Guard Vendor");
        v.setStatus("ACTIVE");
        v.setOrganization(org);
        v = vendorRepository.save(v);

        SetBudgetRequest budgetReq = new SetBudgetRequest();
        budgetReq.setInitialBudget(new BigDecimal("100000.00"));
        budgetReq.setCurrency("INR");
        costService.setProjectBudget(p.getId(), budgetReq, "admin");

        // Mismatched currency rejected cleanly
        RecordExpenseRequest usdExp = new RecordExpenseRequest();
        usdExp.setCategory(CostCategory.MATERIALS);
        usdExp.setAmount(new BigDecimal("500.00"));
        usdExp.setCurrency("USD");
        usdExp.setDescription("Mismatched USD charge");
        final Long pid = p.getId();
        assertThatThrownBy(() -> costService.recordExpense(pid, usdExp, "admin"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Single-currency policy violation");

        // Create DRAFT PO -> cannot record delivery until APPROVED
        CreatePurchaseOrderRequest poReq = new CreatePurchaseOrderRequest();
        poReq.setVendorId(v.getId());
        poReq.setPoReference("PO-GUARD-" + System.currentTimeMillis());
        poReq.setCurrency("INR");
        PurchaseOrderLineDto line = new PurchaseOrderLineDto();
        line.setDescription("Server Rack");
        line.setQuantity(new BigDecimal("10.00"));
        line.setUnitPrice(new BigDecimal("5000.00"));
        poReq.setLines(List.of(line));
        PurchaseOrderDto po = costService.createPurchaseOrder(pid, poReq, "admin");

        RecordDeliveryRequest overDelivery = new RecordDeliveryRequest();
        overDelivery.setQuantityDelivered(new BigDecimal("15.00"));
        overDelivery.setDeliveryReference("CHAL-UNAPPROVED");
        assertThatThrownBy(() -> costService.recordDelivery(po.getId(), overDelivery, "admin"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APPROVED");

        costService.updatePurchaseOrderStatus(po.getId(), PoApprovalStatus.APPROVED, "admin");

        // Over-delivery > ordered qty (10) rejected
        assertThatThrownBy(() -> costService.recordDelivery(po.getId(), overDelivery, "admin"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Over-delivery rejected");

        // Valid partial delivery succeeds; duplicate delivery ref rejected
        RecordDeliveryRequest validDel = new RecordDeliveryRequest();
        validDel.setQuantityDelivered(new BigDecimal("6.00"));
        validDel.setDeliveryReference("CHAL-OK-1");
        costService.recordDelivery(po.getId(), validDel, "admin");
        assertThatThrownBy(() -> costService.recordDelivery(po.getId(), validDel, "admin"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate delivery reference");

        // Unified Preference Model: update via NotificationService persists directly into UserPreference
        NotificationPreferencesDto np = NotificationPreferencesDto.builder()
                .inAppEnabled(true)
                .emailEnabled(true)
                .deadlineRemindersEnabled(false)
                .taskAssignmentsEnabled(true)
                .delayAlertsEnabled(true)
                .recommendationAlertsEnabled(false)
                .build();
        notificationService.updatePreferences("admin", np);
        var up = userPreferenceRepository.findByUser(userRepository.findByUsername("admin").orElseThrow()).orElseThrow();
        assertThat(up.getEmailNotifications()).isTrue();
        assertThat(up.getDeadlineRemindersNotify()).isFalse();
        assertThat(up.getRecommendationAlertsNotify()).isFalse();
    }

    @Test
    @DisplayName("EmailService SMTP transport and Calendar production guard verify cleanly")
    void emailSmtpAndCalendarGuardsVerified() throws Exception {
        JavaMailSender sender = Mockito.mock(JavaMailSender.class);
        MimeMessage mime = new MimeMessage((Session) null);
        Mockito.when(sender.createMimeMessage()).thenReturn(mime);

        EmailService smtpService = new EmailService();
        ReflectionTestUtils.setField(smtpService, "mailSender", sender);
        ReflectionTestUtils.setField(smtpService, "emailEnabled", true);
        ReflectionTestUtils.setField(smtpService, "fromAddress", "ops@syncora.example");

        var status = smtpService.sendTemplatedEmail(
                "engineer@syncora.example",
                "Task Assigned",
                "New Assignment <script>alert(1)</script>",
                "Please review deliverable.",
                "View Task",
                "/tasks/1");
        assertThat(status).isEqualTo(NotificationDeliveryStatus.SENT);
        Mockito.verify(sender, Mockito.times(1)).send(mime);

        // CalendarSyncService rejects mock connection when devMode=false
        Organization org = organizationRepository.findAll().stream().findFirst().orElseThrow();
        ReflectionTestUtils.setField(calendarSyncService, "devMode", false);
        try {
            assertThatThrownBy(() -> calendarSyncService.connect(
                    org.getId(), 1L, CalendarProvider.GOOGLE_CALENDAR, new ConnectCalendarRequest()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("authorizationCode");
        } finally {
            ReflectionTestUtils.setField(calendarSyncService, "devMode", true);
        }
    }

    @Test
    @DisplayName("Reproducible Scheduling Benchmarks (100, 500, 1000, 5000 tasks)")
    void runDeterministicSchedulingBenchmarks() {
        int[] sizes = {100, 500, 1000, 5000};
        System.out.println("=== SYNCORA SCHEDULING BENCHMARK REPORT ===");
        System.out.println("Size | Total(ms) | Schedule+CPM(ms) | Conflicts(ms) | HeapDelta(MB) | DetectedConflicts | CriticalCount");

        for (int n : sizes) {
            List<Task> tasks = new ArrayList<>(n);
            List<TaskDependency> deps = new ArrayList<>(n);
            List<TaskAssignment> assigns = new ArrayList<>(n);
            List<Worker> workers = new ArrayList<>(20);

            for (int w = 0; w < 20; w++) {
                Worker worker = new Worker();
                worker.setId((long) (w + 1));
                worker.setName("Worker-" + w);
                worker.setStatus(WorkerStatus.AVAILABLE);
                worker.setDailyCapacity(8);
                workers.add(worker);
            }

            Project project = new Project();
            project.setId(9999L);
            project.setName("Benchmark-" + n);
            project.setStartDate(LocalDate.of(2026, 11, 2));
            project.setDeadline(LocalDate.of(2027, 6, 30));

            for (int i = 0; i < n; i++) {
                Task t = makeTask((long) (i + 1), "Task-" + i, (i % 5) + 1);
                t.setProject(project);
                t.setPriority(i % 4 == 0 ? Priority.HIGH : Priority.MEDIUM);
                tasks.add(t);

                if (i >= 5 && i % 2 == 0) {
                    deps.add(fs((long) i, tasks.get(i - 5), t));
                }

                TaskAssignment a = new TaskAssignment();
                a.setId((long) (i + 1));
                a.setTask(t);
                a.setWorker(workers.get(i % 20));
                a.setAssignmentType(AssignmentType.WORKER);
                a.setAllocationPercentage(60);
                assigns.add(a);
            }

            Runtime rt = Runtime.getRuntime();
            System.gc();
            long memBefore = rt.totalMemory() - rt.freeMemory();
            long t0 = System.nanoTime();

            schedulingEngine.calculateSchedule(project, tasks, deps);
            CriticalPathResult cpm = criticalPathService.calculate(project.getStartDate(), tasks, deps);
            long t1 = System.nanoTime();

            List<ResourceConflict> conflicts = conflictDetector.detectConflicts(tasks, assigns);
            long t2 = System.nanoTime();
            long memAfter = rt.totalMemory() - rt.freeMemory();

            double schedMs = (t1 - t0) / 1_000_000.0;
            double conflictMs = (t2 - t1) / 1_000_000.0;
            double totalMs = (t2 - t0) / 1_000_000.0;
            double heapMb = Math.max(0.0, (memAfter - memBefore) / (1024.0 * 1024.0));

            System.out.printf("%d | %.2f | %.2f | %.2f | %.2f | %d | %d%n",
                    n, totalMs, schedMs, conflictMs, heapMb, conflicts.size(), cpm.getCriticalTaskIds().size());

            assertThat(cpm.getTaskResults()).hasSize(n);
            assertThat(totalMs).isLessThan(15_000.0);
        }
    }

    private Task makeTask(Long id, String name, int dur) {
        Task t = new Task();
        t.setId(id);
        t.setName(name);
        t.setEstimatedDuration(dur);
        t.setStatus(TaskStatus.TODO);
        return t;
    }

    private TaskDependency fs(Long id, Task pred, Task succ) {
        TaskDependency d = new TaskDependency();
        d.setId(id);
        d.setPredecessorTask(pred);
        d.setSuccessorTask(succ);
        d.setDependencyType(DependencyType.FINISH_TO_START);
        return d;
    }
}
