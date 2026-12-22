package com.prs.scheduler;

import com.prs.entity.Organization;
import com.prs.entity.OrganizationHoliday;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/**
 * Deterministic working-day calculator supporting configurable weekend policies,
 * organization holidays, worker leave dates, working hours, and time zones.
 *
 * Date-boundary semantics:
 * - A task with duration D >= 1 starts on an effective working day (inclusive) counting as Day 1,
 *   and finishes on the D-th working day. Example: start Monday, D = 1 -> Monday; D = 5 -> Friday.
 * - A milestone task with duration 0 starts and finishes on the effective working day itself.
 */
@Service
public class WorkingDayCalculator {

    private static final int MAX_SEARCH_DAYS = 36500; // Safety guard (~100 years) if calendar has zero working days

    public LocalDate calculateFinishDate(LocalDate startDate, int durationWorkingDays) {
        return calculateFinishDate(startDate, durationWorkingDays, WorkCalendarConfig.defaultWorkWeek());
    }

    public LocalDate calculateFinishDate(LocalDate startDate, int durationWorkingDays, WorkCalendarConfig config) {
        if (durationWorkingDays < 0) {
            throw new IllegalArgumentException("Task duration cannot be negative: " + durationWorkingDays);
        }
        WorkCalendarConfig effectiveConfig = safeConfig(config);
        LocalDate currentDate = getEffectiveStartDate(startDate, effectiveConfig);
        if (durationWorkingDays <= 1) {
            return currentDate;
        }

        int daysAdded = 1;
        while (daysAdded < durationWorkingDays) {
            currentDate = getNextWorkingDay(currentDate, effectiveConfig);
            daysAdded++;
        }
        return currentDate;
    }

    public LocalDate getEffectiveStartDate(LocalDate date) {
        return getEffectiveStartDate(date, WorkCalendarConfig.defaultWorkWeek());
    }

    public LocalDate getEffectiveStartDate(LocalDate date, WorkCalendarConfig config) {
        WorkCalendarConfig effectiveConfig = safeConfig(config);
        LocalDate base = date != null ? date : LocalDate.now(effectiveConfig.getTimeZone());
        if (isWorkingDay(base, effectiveConfig)) {
            return base;
        }
        return getNextWorkingDay(base, effectiveConfig);
    }

    public LocalDate getNextWorkingDay(LocalDate date) {
        return getNextWorkingDay(date, WorkCalendarConfig.defaultWorkWeek());
    }

    public LocalDate getNextWorkingDay(LocalDate date, WorkCalendarConfig config) {
        WorkCalendarConfig effectiveConfig = safeConfig(config);
        assertHasWorkingDay(effectiveConfig);
        LocalDate nextDate = date.plusDays(1);
        int checked = 0;
        while (!isWorkingDay(nextDate, effectiveConfig)) {
            nextDate = nextDate.plusDays(1);
            if (++checked > MAX_SEARCH_DAYS) {
                throw new IllegalStateException("No working day found within search window.");
            }
        }
        return nextDate;
    }

    public LocalDate getPreviousWorkingDay(LocalDate date, WorkCalendarConfig config) {
        WorkCalendarConfig effectiveConfig = safeConfig(config);
        assertHasWorkingDay(effectiveConfig);
        LocalDate prevDate = date.minusDays(1);
        int checked = 0;
        while (!isWorkingDay(prevDate, effectiveConfig)) {
            prevDate = prevDate.minusDays(1);
            if (++checked > MAX_SEARCH_DAYS) {
                throw new IllegalStateException("No previous working day found within search window.");
            }
        }
        return prevDate;
    }

    public LocalDate addWorkingDays(LocalDate startDate, int workingDays) {
        return addWorkingDays(startDate, workingDays, WorkCalendarConfig.defaultWorkWeek());
    }

    public LocalDate addWorkingDays(LocalDate startDate, int workingDays, WorkCalendarConfig config) {
        WorkCalendarConfig effectiveConfig = safeConfig(config);
        LocalDate current = getEffectiveStartDate(startDate, effectiveConfig);
        if (workingDays >= 0) {
            for (int i = 0; i < workingDays; i++) {
                current = getNextWorkingDay(current, effectiveConfig);
            }
        } else {
            for (int i = 0; i < Math.abs(workingDays); i++) {
                current = getPreviousWorkingDay(current, effectiveConfig);
            }
        }
        return current;
    }

    public int calculateWorkingDaysBetween(LocalDate start, LocalDate end) {
        return calculateWorkingDaysBetween(start, end, WorkCalendarConfig.defaultWorkWeek());
    }

    public int calculateWorkingDaysBetween(LocalDate start, LocalDate end, WorkCalendarConfig config) {
        if (start == null || end == null || start.isEqual(end)) {
            return 0;
        }
        WorkCalendarConfig effectiveConfig = safeConfig(config);

        boolean negative = start.isAfter(end);
        LocalDate from = negative ? end : start;
        LocalDate to = negative ? start : end;

        int count = 0;
        LocalDate curr = from;
        while (curr.isBefore(to)) {
            curr = curr.plusDays(1);
            if (isWorkingDay(curr, effectiveConfig)) {
                count++;
            }
        }
        return negative ? -count : count;
    }

    public boolean isWorkingDay(LocalDate date) {
        return isWorkingDay(date, WorkCalendarConfig.defaultWorkWeek());
    }

    public boolean isWorkingDay(LocalDate date, WorkCalendarConfig config) {
        return safeConfig(config).isWorkingDay(date);
    }

    public double calculateDailyAllocatedHours(int allocationPercentage, WorkCalendarConfig config) {
        WorkCalendarConfig effectiveConfig = safeConfig(config);
        int hours = effectiveConfig.getDailyWorkingHours() > 0 ? effectiveConfig.getDailyWorkingHours() : 8;
        return Math.round((allocationPercentage / 100.0) * hours * 100.0) / 100.0;
    }

    public WorkCalendarConfig fromOrganization(
            Organization org,
            Collection<OrganizationHoliday> holidays,
            Collection<LocalDate> workerUnavailableDates) {
        Set<DayOfWeek> weekends = EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        int dailyHours = 8;
        ZoneId zoneId = ZoneId.of("Asia/Kolkata");

        if (org != null) {
            if (org.getWeekendDays() != null && !org.getWeekendDays().isBlank()) {
                EnumSet<DayOfWeek> parsed = EnumSet.noneOf(DayOfWeek.class);
                for (String token : org.getWeekendDays().split(",")) {
                    String trimmed = token.trim().toUpperCase();
                    if (!trimmed.isEmpty()) {
                        try {
                            parsed.add(DayOfWeek.valueOf(trimmed));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                if (!parsed.isEmpty()) {
                    weekends = parsed;
                }
            }
            if (org.getDailyWorkingHours() != null && org.getDailyWorkingHours() > 0) {
                dailyHours = org.getDailyWorkingHours();
            }
            if (org.getTimeZone() != null && !org.getTimeZone().isBlank()) {
                try {
                    zoneId = ZoneId.of(org.getTimeZone().trim());
                } catch (Exception ignored) {
                }
            }
        }

        Set<LocalDate> holidayDates = new HashSet<>();
        if (holidays != null) {
            for (OrganizationHoliday h : holidays) {
                if (h != null && h.getHolidayDate() != null) {
                    holidayDates.add(h.getHolidayDate());
                }
            }
        }

        Set<LocalDate> unavailable = workerUnavailableDates != null ? new HashSet<>(workerUnavailableDates) : Set.of();
        return WorkCalendarConfig.builder()
                .weekendDays(weekends)
                .holidays(holidayDates)
                .unavailableDates(unavailable)
                .dailyWorkingHours(dailyHours)
                .timeZone(zoneId)
                .build();
    }

    private WorkCalendarConfig safeConfig(WorkCalendarConfig config) {
        return config != null ? config : WorkCalendarConfig.defaultWorkWeek();
    }

    private void assertHasWorkingDay(WorkCalendarConfig config) {
        if (config.getWeekendDays() != null && config.getWeekendDays().size() >= 7) {
            throw new IllegalStateException("Work calendar cannot configure all 7 days of the week as non-working days.");
        }
    }
}
