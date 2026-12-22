package com.prs.scheduler;

import lombok.Builder;
import lombok.Value;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Configurable working-day calendar policy supporting custom weekend days,
 * organization holidays, worker blackout/leave dates, daily working hours, and time zones.
 */
@Value
@Builder
public class WorkCalendarConfig {

    @Builder.Default
    Set<DayOfWeek> weekendDays = EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

    @Builder.Default
    Set<LocalDate> holidays = Collections.emptySet();

    @Builder.Default
    Set<LocalDate> unavailableDates = Collections.emptySet();

    @Builder.Default
    int dailyWorkingHours = 8;

    @Builder.Default
    ZoneId timeZone = ZoneId.of("Asia/Kolkata");

    public static WorkCalendarConfig defaultWorkWeek() {
        return WorkCalendarConfig.builder().build();
    }

    public boolean isWorkingDay(LocalDate date) {
        if (date == null) {
            return false;
        }
        if (weekendDays != null && weekendDays.contains(date.getDayOfWeek())) {
            return false;
        }
        if (holidays != null && holidays.contains(date)) {
            return false;
        }
        if (unavailableDates != null && unavailableDates.contains(date)) {
            return false;
        }
        return true;
    }
}
