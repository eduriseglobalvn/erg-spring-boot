package com.erg.ergspringboot.lms.internal.activity;

import com.erg.ergspringboot.lms.internal.activity.HomeActivityResponses.HomeActivityDay;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityResponses.HomeActivityHour;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityResponses.HomeActivityResponse;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityResponses.HomeActivitySchool;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityResponses.HomeActivitySoFar;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The home page charts of the admin and the teacher, read from the rollup tables only (three small queries keyed by
 * tenant and day; lms_attempts is never touched). The caller sees the classes of {@link ActivityScope}.
 */
@Component
// Without a tenant-aware transaction the tenant GUC is never set and RLS hides every row from the runtime role.
@Transactional(value = "postgresTransactionManager", readOnly = true)
public class HomeActivityReader {

    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final int MIN_DAYS = 14;
    static final int MAX_DAYS = 90;
    /** Days that carry active students (lms_activity_student_days keeps 15). */
    private static final int ACTIVE_DAYS = 14;
    private static final int SCHOOL_DAYS = 7;
    private static final int HOUR_AVERAGE_DAYS = 7;

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    @Autowired
    public HomeActivityReader(NamedParameterJdbcTemplate jdbc) {
        this(jdbc, Clock.system(ZONE));
    }

    HomeActivityReader(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public HomeActivityResponse read(UserAccessContext access, Integer requestedDays, String schoolId) {
        int days = Math.max(MIN_DAYS, Math.min(MAX_DAYS, requestedDays == null ? MAX_DAYS : requestedDays));
        ActivityScope scope = ActivityScope.of(access, schoolId);
        LocalDateTime now = LocalDateTime.now(clock.withZone(ZONE));
        LocalDate today = now.toLocalDate();
        LocalDate from = today.minusDays(days - 1L);

        int[] practice = new int[days];
        int[] test = new int[days];
        double[] scoreSum = new double[days];
        int[] scored = new int[days];
        Map<String, int[]> bySchool = new TreeMap<>();
        jdbc.query("""
                select day, kind, school_id, sum(submissions) as submissions, sum(score_sum) as score_sum,
                       sum(scored_count) as scored_count
                from lms_activity_daily
                where tenant_id = :tenant and day between :from and :to
                """ + ActivityScope.SQL + " group by day, kind, school_id", range(scope, from, today), row -> {
            LocalDate day = row.getObject("day", LocalDate.class);
            int index = (int) (day.toEpochDay() - from.toEpochDay());
            int submissions = row.getInt("submissions");
            if ("testing".equals(row.getString("kind"))) test[index] += submissions;
            else practice[index] += submissions;
            scoreSum[index] += row.getDouble("score_sum");
            scored[index] += row.getInt("scored_count");
            int schoolIndex = index - (days - SCHOOL_DAYS);
            if (schoolIndex >= 0) {
                bySchool.computeIfAbsent(row.getString("school_id"), id -> new int[SCHOOL_DAYS])[schoolIndex] += submissions;
            }
        });

        LocalDate lastWeek = today.minusDays(7);
        double[] soFar = new double[2]; // {submissions, activeStudents}
        Map<LocalDate, Integer> active = new HashMap<>();
        LocalDate activeFrom = today.minusDays(ACTIVE_DAYS - 1L);
        jdbc.query("""
                select day, first_hour, count(*) as students
                from lms_activity_student_days
                where tenant_id = :tenant and day between :from and :to
                """ + ActivityScope.SQL + " group by day, first_hour", range(scope, activeFrom, today), row -> {
            LocalDate day = row.getObject("day", LocalDate.class);
            int students = row.getInt("students");
            active.merge(day, students, Integer::sum);
            if (lastWeek.equals(day)) soFar[1] += students * passed(row.getInt("first_hour"), now);
        });

        int[] hourToday = new int[24];
        int[] hourBefore = new int[24];
        jdbc.query("""
                select hour, day, sum(submissions) as submissions
                from lms_activity_hourly
                where tenant_id = :tenant and day between :from and :to
                """ + ActivityScope.SQL + " group by 1, 2",
                range(scope, today.minusDays(HOUR_AVERAGE_DAYS), today), row -> {
            int hour = row.getInt("hour");
            if (hour < 0 || hour > 23) return;
            LocalDate day = row.getObject("day", LocalDate.class);
            int submissions = row.getInt("submissions");
            if (today.equals(day)) hourToday[hour] += submissions;
            else hourBefore[hour] += submissions;
            if (lastWeek.equals(day)) soFar[0] += submissions * passed(hour, now);
        });

        List<HomeActivityDay> dayList = new ArrayList<>(days);
        for (int i = 0; i < days; i++) {
            LocalDate day = from.plusDays(i);
            dayList.add(new HomeActivityDay(day.toString(), practice[i], test[i], round(scoreSum[i]), scored[i],
                    day.isBefore(activeFrom) ? null : active.getOrDefault(day, 0)));
        }
        List<HomeActivityHour> hours = new ArrayList<>(24);
        for (int hour = 0; hour < 24; hour++) {
            hours.add(new HomeActivityHour(hour, hourToday[hour], round((double) hourBefore[hour] / HOUR_AVERAGE_DAYS)));
        }
        List<HomeActivitySchool> schools = new ArrayList<>(bySchool.size());
        bySchool.forEach((id, counts) -> schools.add(new HomeActivitySchool(id, java.util.Arrays.stream(counts).boxed().toList())));
        return new HomeActivityResponse(today.toString(), dayList, hours, schools,
                new HomeActivitySoFar((int) Math.round(soFar[0]), (int) Math.round(soFar[1])));
    }

    /** The share of {@code hour} that is over at {@code now}: 1 for earlier hours, 0 for later ones. */
    private static double passed(int hour, LocalDateTime now) {
        if (hour == now.getHour()) return now.getMinute() / 60.0;
        return hour < now.getHour() ? 1 : 0;
    }

    private static MapSqlParameterSource range(ActivityScope scope, LocalDate from, LocalDate to) {
        return scope.params().addValue("from", from).addValue("to", to);
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
