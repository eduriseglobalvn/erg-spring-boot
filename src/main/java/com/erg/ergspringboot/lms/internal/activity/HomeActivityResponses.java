package com.erg.ergspringboot.lms.internal.activity;

import java.util.List;

/** Payload of {@code GET /api/v1/lms/home/activity}; every series is continuous (days without hand-ins are zeros). */
public final class HomeActivityResponses {

    private HomeActivityResponses() {
    }

    /**
     * @param today   the current Vietnam day, the last entry of {@code days}
     * @param days    oldest first
     * @param hours   24 entries, hour 0..23 of today
     * @param schools hand-ins of the last 7 days per school in scope
     * @param lastWeekSoFar the same weekday last week up to the current time of day, to compare a day that is not over
     */
    public record HomeActivityResponse(String today, List<HomeActivityDay> days, List<HomeActivityHour> hours,
                                List<HomeActivitySchool> schools, HomeActivitySoFar lastWeekSoFar) { }

    /**
     * @param scoreSum       sum of percent (0-100) over the hand-ins whose score is final; average = scoreSum / scoredCount
     * @param activeStudents students with at least one hand-in that day; null for days older than 14 days
     */
    public record HomeActivityDay(String date, int practice, int test, double scoreSum, int scoredCount, Integer activeStudents) { }

    /** @param average hand-ins in this hour averaged over the 7 days before today */
    public record HomeActivityHour(int hour, int today, double average) { }

    /** The hour under way counts for the share of it that has passed. */
    public record HomeActivitySoFar(int submissions, int activeStudents) { }

    /** @param submissions hand-ins of the last 7 days, oldest first, today last */
    public record HomeActivitySchool(String schoolId, List<Integer> submissions) { }
}
