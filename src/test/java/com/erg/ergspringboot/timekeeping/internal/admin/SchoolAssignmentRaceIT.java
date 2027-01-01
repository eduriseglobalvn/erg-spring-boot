package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** An edit and a stop of one assignment at the same moment, on real connections and committed data. */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SchoolAssignmentRaceIT extends AdminITBase {

    @Autowired SchoolAssignmentService service;
    @MockitoBean TeachingPeriodReadPort timetable;

    private final List<TeachingPeriod> events = new ArrayList<>();
    private volatile CountDownLatch editIsReading;
    private final CountDownLatch stopIsDone = new CountDownLatch(1);
    private String t;
    private String a;
    private String u;

    @BeforeEach
    void seed() {
        t = "tkedit-" + UUID.randomUUID().toString().substring(0, 8);
        a = t + "-A";
        u = t + "-u1";
        events.clear();
        editIsReading = null;
        transactions.executeWithoutResult(tx -> {
            school(t, a, a);
            site(t, a, a + "-site", 100);
            teacher(t, u, a, "Người A");
        });
        events.add(period(u, a, TODAY, "14:00", "15:30", 6, 1));
        events.add(period(u, a, TODAY.plusDays(6), "08:00", "08:45", 2, 1));
        forgetCachedSchoolSetup();
        when(timetable.periods(anyString(), any(), any(), anyString(), any(), any())).thenAnswer(call -> {
            CountDownLatch reading = editIsReading;
            if (reading != null) {
                editIsReading = null;
                reading.countDown();
                // the stop finishes here if nothing holds it back; with the row locked it waits and this times out
                stopIsDone.await(3, TimeUnit.SECONDS);
            }
            return List.copyOf(events);
        });
    }

    @AfterEach
    void clean() {
        deleteSchoolRows(t, u);
    }

    @Test
    void anEditAtTheSameMomentNeverUndoesAStop() throws Exception {
        String id = service.create(t, SchoolScope.TENANT, "admin",
                new SchoolAssignmentCommand(u, a, List.of("4-PM-6"), TODAY, TODAY.plusDays(20))).id();
        CountDownLatch reading = new CountDownLatch(1);
        editIsReading = reading;
        try (var pool = Executors.newFixedThreadPool(2)) {
            var edit = pool.submit(() -> service.update(t, SchoolScope.TENANT, "admin", id,
                    new SchoolAssignmentCommand(u, a, List.of("3-AM-2"), TODAY, TODAY.plusDays(20))));
            assertThat(reading.await(20, TimeUnit.SECONDS)).isTrue();
            var stop = pool.submit(() -> {
                service.stop(t, SchoolScope.TENANT, "admin", id);
                stopIsDone.countDown();
                return null;
            });
            stop.get(60, TimeUnit.SECONDS);
            try {
                edit.get(60, TimeUnit.SECONDS);
            } catch (ExecutionException refused) {
                // an edit that arrives after the stop is refused, which is fine too
            }
        }

        assertThat(transactions.<Integer>execute(tx -> jdbc.queryForObject(
                "select count(*) from tk_school_assignments where tenant_id = ? and stopped_at is null",
                Integer.class, t))).isZero();
    }
}
