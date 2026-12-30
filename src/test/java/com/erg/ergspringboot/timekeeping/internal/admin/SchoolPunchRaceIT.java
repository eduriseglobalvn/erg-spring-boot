package com.erg.ergspringboot.timekeeping.internal.admin;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchResult;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.school.SchoolPunchService;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Two punches at the same moment, on real connections and committed data. Both are held at the timetable read, after
 * every early check, so they always meet at the write.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SchoolPunchRaceIT extends AdminITBase {

    @Autowired SchoolAssignmentService assignments;
    @Autowired SchoolPunchService punches;
    @MockitoBean TeachingPeriodReadPort timetable;
    @MockitoBean Clock clock;

    private final List<TeachingPeriod> events = new ArrayList<>();
    private volatile CyclicBarrier gate;
    private String t;
    private String a;
    private String b;
    private String u;

    @BeforeEach
    void seed() {
        t = "tkrace-" + UUID.randomUUID().toString().substring(0, 8);
        a = t + "-A";
        b = t + "-B";
        u = t + "-u1";
        setClock(clock, instant(TODAY, "07:00"));
        events.clear();
        gate = null;
        // the pool does not auto-commit: the rows must be committed for the other connections to see them
        transactions.executeWithoutResult(tx -> rows());
        forgetCachedSchoolSetup();
        when(timetable.periods(anyString(), any(), any(), anyString(), any(), any())).thenAnswer(call -> {
            CyclicBarrier held = gate;
            if (held != null) held.await(20, TimeUnit.SECONDS);
            String school = call.getArgument(4);
            return events.stream().filter(e -> school == null || e.schoolId().equals(school)).toList();
        });
        for (String school : List.of(a, b)) {
            assignments.create(t, SchoolScope.TENANT, "admin",
                    new SchoolAssignmentCommand(u, school, List.of("4-PM-6"), TODAY, TODAY));
        }
        setClock(clock, instant(TODAY, "14:00"));
    }

    private void rows() {
        for (String school : List.of(a, b)) {
            jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                    + " values (?, ?, ?, ?, 'school', 'active', now(), now())", school, t, school, school);
            jdbc.update("insert into tk_sites (id, tenant_id, school_id, name, lat, lng) values (?, ?, ?, 'Cổng', 10.7, 106.6)",
                    school + "-site", t, school);
            events.add(new TeachingPeriod(UUID.randomUUID().toString(), u, "Người A", "MAIN", "c1", "6A1", "s1",
                    "Tin học", school, school, "l1", "Khối 6", instant(TODAY, "14:00"), instant(TODAY, "15:30"), 6, 2,
                    "grade-6", List.of()));
        }
        teacher(t, u, a, "Người A");
    }

    @AfterEach
    void clean() {
        transactions.executeWithoutResult(tx -> {
            for (String table : List.of("tk_school_punches", "tk_school_assignments", "tk_audit_log", "tk_sites")) {
                jdbc.update("delete from " + table + " where tenant_id = ?", t);
            }
            jdbc.update("delete from user_roles where user_id = ?", u);
            jdbc.update("delete from user_access_scopes where user_id = ?", u);
            jdbc.update("delete from users where id = ?", u);
            jdbc.update("delete from education_units where tenant_id = ?", t);
        });
    }

    private List<SchoolPunchResult> together(String schoolOne, String keyOne, String schoolTwo, String keyTwo)
            throws Exception {
        gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> punches.punch(t, u, keyOne, command(schoolOne)));
            var two = pool.submit(() -> punches.punch(t, u, keyTwo, command(schoolTwo)));
            return List.of(one.get(60, TimeUnit.SECONDS), two.get(60, TimeUnit.SECONDS));
        }
    }

    private static SchoolPunchCommand command(String school) {
        return new SchoolPunchCommand(school, IN, 10.7, 106.6, 10.0, false);
    }

    private int stored() {
        return transactions.execute(tx ->
                jdbc.queryForObject("select count(*) from tk_school_punches where tenant_id = ?", Integer.class, t));
    }

    @Test
    void twoKeysAtOnceStoreOnePunchAndSayItWasAlreadyThere() throws Exception {
        List<SchoolPunchResult> results = together(a, "k1", a, "k2");

        assertThat(results).extracting(SchoolPunchResult::alreadyPunched).containsExactlyInAnyOrder(false, true);
        assertThat(stored()).isEqualTo(1);
    }

    @Test
    void theSameKeyAtOnceIsAReplay() throws Exception {
        List<SchoolPunchResult> results = together(a, "same", a, "same");

        assertThat(results.get(0)).isEqualTo(results.get(1));
        assertThat(results.get(0).alreadyPunched()).isFalse();
        assertThat(stored()).isEqualTo(1);
    }

    @Test
    void oneKeyUsedForTwoSchoolsAtOnceGivesTheStoredPunchNotAnError() throws Exception {
        List<SchoolPunchResult> results = together(a, "same", b, "same");

        assertThat(results.get(0)).isEqualTo(results.get(1));
        assertThat(stored()).isEqualTo(1);
    }
}
