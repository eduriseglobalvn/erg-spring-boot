package com.erg.ergspringboot.timekeeping;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.calendar.CalendarHolidayPort;
import com.erg.ergspringboot.calendar.CalendarReadPort;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.lms.LessonLogReportPort;
import com.erg.ergspringboot.lms.LessonReportNotifier;
import com.erg.ergspringboot.notifications.NotificationAdminOperations;
import com.erg.ergspringboot.platform.events.ClusterJobLock;
import com.erg.ergspringboot.platform.security.ErgPolicyService;
import com.erg.ergspringboot.users.EmployeeDirectory;
import com.erg.ergspringboot.users.UserDirectoryPort;
import com.erg.ergspringboot.users.EducationUnitDirectory;
import com.erg.ergspringboot.users.UserPlacementDirectory;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Dependency rules are verified for every module in ModulithVerificationTest; this checks the module boots alone. */
@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.STANDALONE)
@ActiveProfiles("test")
// The slice runs no Flyway (FlywayConfig is outside the module); TimekeepingRepositoryIT covers the schema.
@TestPropertySource(properties = "spring.jpa.properties.jakarta.persistence.schema-generation.database.action=none")
class TimekeepingModuleTest {

    // Collaborators from other modules and from platform (not a module), outside the standalone slice.
    @MockitoBean CalendarReadPort calendar;
    @MockitoBean CalendarHolidayPort holidayPeriods;
    @MockitoBean TeachingPeriodReadPort teachingPeriods;
    @MockitoBean LessonLogReportPort lessonLog;
    @MockitoBean LessonReportNotifier lessonReportNotifier;
    @MockitoBean NotificationAdminOperations notifications;
    @MockitoBean EducationUnitDirectory educationUnits;
    @MockitoBean UserPlacementDirectory placement;
    @MockitoBean ClusterJobLock jobLock;
    @MockitoBean com.erg.ergspringboot.lms.LmsReadCacheInvalidator lmsCaches;
    @MockitoBean ErgPolicyService policy;
    @MockitoBean com.erg.ergspringboot.platform.storage.PrivateObjectStorage photoStorage; // platform, outside the slice
    @MockitoBean UserDirectoryPort users;
    @MockitoBean EmployeeDirectory profiles;

    @Autowired
    private ApplicationContext context;

    @Test
    void moduleBootstrapsWithItsFacadeAndClock() {
        assertThat(context.getBean(TimekeepingOperations.class)).isNotNull();
        assertThat(context.getBean(Clock.class)).isNotNull();
    }
}
