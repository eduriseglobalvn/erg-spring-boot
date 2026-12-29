package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.notifications.NotificationResponses.AdminSendResponse;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayDashboard;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPerson;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

/** One school of 130 teachers on Thu 12/11/2026: 112 punched in, 1 on leave. */
abstract class TodaySampleITBase extends AdminITBase {

    static final String T = "tk-today-it";
    static final String SCHOOL = "sch_today";
    static final Instant SEVEN_LOCAL = Instant.parse("2026-11-12T00:00:00Z"); // 07:00 in Vietnam

    @Autowired TodayDashboardService dashboard;

    String flagged;

    @BeforeEach
    void seed() {
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, 'Cơ sở A', ?, 'school', 'active', now(), now())", SCHOOL, T, SCHOOL);
        jdbc.update("insert into tk_shifts (id, tenant_id, school_id, name, start_time, end_time, work_units, weekdays,"
                + " created_at) values ('shift_today', ?, ?, 'Ca sáng', '07:30', '11:30', 1.0, '{1,2,3,4,5}',"
                + " '2020-01-01')", T, SCHOOL);
        for (int i = 0; i < 130; i++) teacher(T, u(i), SCHOOL, "Giáo viên " + i);
        for (int i = 0; i < 112; i++) { // IN at 07:mm with mm = i % 60
            String id = punch(T, SCHOOL, u(i), "IN", SEVEN_LOCAL.plusSeconds(60L * (i % 60)), i == 0 ? "FLAGGED" : "VALID");
            if (i == 0) flagged = id;
        }
        punch(T, SCHOOL, u(1), "OUT", SEVEN_LOCAL.plusSeconds(60L * 20), "VALID");
        punch(T, SCHOOL, u(120), "IN", SEVEN_LOCAL.plusSeconds(60L * 16), "REJECTED");
        int[] late = {10, 10, 8, 7, 6, 6}; // 47 minutes
        for (int i = 0; i < late.length; i++) day(T, SCHOOL, u(i), TODAY, "LATE_EARLY", "1.0", late[i], null);
        request(T, SCHOOL, u(129), "LEAVE", "ANNUAL", TODAY, TODAY, "APPROVED");
        when(calendar.teachersWithPeriodStarting(eq(T), anyCollection(), any(), any()))
                .thenReturn(Set.of(u(128), u(127), u(5)));
        when(notifications.send(any(), any(), any())).thenReturn(new AdminSendResponse("n1", 1, 0));
    }

    static TodayPerson person(TodayDashboard today, String userId) {
        return today.people().stream().filter(p -> p.userId().equals(userId)).findFirst().orElseThrow();
    }

    void secondSchool() {
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, 'Cơ sở B', ?, 'school', 'active', now(), now())", "sch_today_b", T, "sch_today_b");
        jdbc.update("insert into tk_shifts (id, tenant_id, school_id, name, start_time, end_time, work_units, weekdays,"
                + " created_at) values ('shift_today_b', ?, 'sch_today_b', 'Ca sáng', '07:30', '11:30', 1.0, '{1,2,3,4,5}',"
                + " '2020-01-01')", T);
        teacher(T, "td_b0", "sch_today_b", "Giáo viên B");
        punch(T, "sch_today_b", "td_b0", "IN", SEVEN_LOCAL, "VALID");
    }

    static String u(int i) {
        return "td_" + i;
    }
}
