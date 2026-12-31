package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** TODAY is Thursday 12/11/2026; u1 teaches at school A on Wednesdays and Thursdays. */
abstract class SchoolAssignmentITBase extends AdminITBase {

    protected static final String T = "tk-school-it";

    protected static final String A = "sa-" + T;

    protected static final String B = "sb-" + T;

    protected static final String U = "u1-" + T;

    protected static final String ADMIN = "admin-" + T;

    protected static final String THU = "4-PM-6";

    protected static final String WED = "3-AM-2";

    @Autowired protected SchoolAssignmentService service;

    @Autowired protected org.springframework.test.web.servlet.MockMvc mvc;

    @Autowired protected SiteShiftConfigService sitesShifts;
    @Autowired protected SiteConfigService siteConfigs;

    @MockitoBean protected TeachingPeriodReadPort timetable;

    /** Mutable: a test drops a slot from the published timetable. */
    protected final List<TeachingPeriod> events = new ArrayList<>();

    @BeforeEach
    void seed() {
        for (String school : List.of(A, B)) {
            school(T, school, school);
        }
        site(T, A, "site-" + T, 100);
        teacher(T, U, A, "Người A");
        events.clear();
        for (LocalDate week = TODAY; week.isBefore(TODAY.plusDays(60)); week = week.plusWeeks(1)) {
            events.add(period(U, A, week, "14:00", "15:30", 6, 2));
            events.add(period(U, A, week.plusWeeks(1).with(DayOfWeek.WEDNESDAY), "08:00", "08:45", 2, 1));
        }
        stubTimetable(timetable, events);
    }

    protected static SchoolAssignmentCommand command(LocalDate from, LocalDate to, String... slotIds) {
        return new SchoolAssignmentCommand(U, A, List.of(slotIds), from, to);
    }

    protected SchoolAssignment create(LocalDate from, LocalDate to, String... slotIds) {
        return service.create(T, SchoolScope.TENANT, ADMIN, command(from, to, slotIds));
    }

    protected void refused(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(TimekeepingException.class,
                e -> assertThat(e.getCode()).isEqualTo(code));
    }
}
