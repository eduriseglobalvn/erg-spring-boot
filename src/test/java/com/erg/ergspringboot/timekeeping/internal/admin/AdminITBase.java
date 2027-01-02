package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.ErgSpringApplication;
import com.erg.ergspringboot.calendar.CalendarReadPort;
import com.erg.ergspringboot.calendar.LessonReportCounter;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.notifications.NotificationAdminOperations;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.testcontainers.DockerClientFactory;

/**
 * One shared Spring context (PostgreSQL, MockMvc, clock fixed at Thu 12/11/2026 08:00 Vietnam) for the admin
 * service tests and the admin/approval controller IT, plus small row builders.
 */
@ActiveProfiles("test")
@SpringBootTest(classes = {ErgSpringApplication.class, AdminITBase.FixedClock.class, AdminITBase.ReportStub.class})
@AutoConfigureMockMvc
@Transactional
@EnabledIf("com.erg.ergspringboot.timekeeping.internal.admin.AdminITBase#postgresAvailable")
public abstract class AdminITBase {

    public static final Instant NOW = Instant.parse("2026-11-12T01:00:00Z");
    public static final LocalDate TODAY = LocalDate.of(2026, 11, 12);

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    @TestConfiguration
    public static class FixedClock {
        @Bean
        @Primary
        Clock fixedTimekeepingClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    /** Stands in for the module that owns lesson reports: a period whose note is "REPORTED" has one. */
    @TestConfiguration
    public static class ReportStub {
        @Bean
        @Primary
        LessonReportCounter testLessonReports(JdbcTemplate jdbc) {
            return (tenantId, ids) -> ids.isEmpty() ? Set.of() : Set.copyOf(jdbc.queryForList(
                    "select id from teaching_schedule_events where tenant_id = ? and note = 'REPORTED' and id = any (?)",
                    String.class, tenantId, ids.toArray(String[]::new)));
        }
    }

    @Autowired org.springframework.cache.CacheManager cacheManager;

    /** Tests seed shifts/sites with JDBC inside rolled-back transactions, which no eviction sees. */
    @org.junit.jupiter.api.BeforeEach
    void forgetCachedSchoolSetup() {
        var cache = cacheManager.getCache("timekeepingSchoolSetup");
        if (cache != null) cache.clear();
    }

    @MockitoBean protected CalendarReadPort calendar;
    @MockitoBean protected NotificationAdminOperations notifications;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected TransactionTemplate transactions;
    @PersistenceContext protected EntityManager entityManager;

    /** For a test that moves through the day: it declares its own {@code @MockitoBean Clock} and sets it here. */
    protected static void setClock(Clock mock, Instant now) {
        lenient().when(mock.instant()).thenReturn(now);
        lenient().when(mock.getZone()).thenReturn(WorkContextResolver.ZONE);
        lenient().doAnswer(call -> Clock.fixed(now, call.getArgument(0))).when(mock).withZone(any());
    }

    /** {@code time} ("HH:mm") of {@code date} in Vietnam. */
    protected static Instant instant(LocalDate date, String time) {
        return date.atTime(LocalTime.parse(time)).atZone(WorkContextResolver.ZONE).toInstant();
    }

    /** Pushes pending JPA writes so plain JDBC assertions see them. */
    protected void flush() {
        entityManager.flush();
    }

    /** An active school of the tenant. */
    protected void school(String tenant, String id, String name) {
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, ?, ?, 'school', 'active', now(), now())", id, tenant, name, id);
    }

    /** A punch location of {@code school}; the tests' one spot is (10.7, 106.6). */
    protected void site(String tenant, String school, String id, int radius) {
        jdbc.update("insert into tk_sites (id, tenant_id, school_id, name, lat, lng, radius_m)"
                + " values (?, ?, ?, 'Cổng', 10.7, 106.6, ?)", id, tenant, school, radius);
        forgetCachedSchoolSetup();
    }

    /** One published period of {@code user}; the school's name is its id. */
    protected static TeachingPeriod period(String user, String school, LocalDate date, String from, String to, int no,
            int count) {
        return new TeachingPeriod(UUID.randomUUID().toString(), user, "Người A", "MAIN", "c1", "6A1", "s1", "Tin học",
                school, school, "l1", "Khối 6", instant(date, from), instant(date, to), no, count, "grade-6", List.of());
    }

    /** {@code timetable} answers from {@code events}, filtered by dates, school and teacher as the real port is. */
    protected static void stubTimetable(TeachingPeriodReadPort timetable, List<TeachingPeriod> events) {
        when(timetable.periods(anyString(), any(), any(), anyString(), any(), any())).thenAnswer(call -> {
            LocalDate from = call.getArgument(1);
            LocalDate to = call.getArgument(2);
            String school = call.getArgument(4);
            String teacher = call.getArgument(5);
            return events.stream().filter(e -> {
                LocalDate day = e.start().atZone(WorkContextResolver.ZONE).toLocalDate();
                return !day.isBefore(from) && !day.isAfter(to) && (school == null || e.schoolId().equals(school))
                        && (teacher == null || e.teacherUserId().equals(teacher));
            }).toList();
        });
    }

    /** For tests that commit: removes the tenant's school-punch rows, schools and {@code user}. */
    protected void deleteSchoolRows(String tenant, String user) {
        transactions.executeWithoutResult(tx -> {
            for (String table : List.of("tk_school_punches", "tk_school_assignments", "tk_audit_log", "tk_sites")) {
                jdbc.update("delete from " + table + " where tenant_id = ?", tenant);
            }
            jdbc.update("delete from user_roles where user_id = ?", user);
            jdbc.update("delete from user_access_scopes where user_id = ?", user);
            jdbc.update("delete from users where id = ?", user);
            jdbc.update("delete from education_units where tenant_id = ?", tenant);
        });
    }

    public static boolean postgresAvailable() {
        String url = System.getProperty("erg.test.postgres.url", System.getenv("ERG_TEST_POSTGRES_URL"));
        if (url != null && !url.isBlank()) return true;
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    public static ErgPrincipal principal(String tenant, String userId, String... permissions) {
        return new ErgPrincipal(userId, "session", tenant, List.of(), List.of(permissions), List.of(), List.of(),
                "STAFF", null, Map.of());
    }

    /** An ACTIVE teacher (holds timekeeping.self through role_lms_teacher) scoped to {@code school}. */
    protected void teacher(String tenant, String id, String school, String name) {
        jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                + " values (?, ?, ?, ?, 'active', now(), now())", id, tenant, id + "@example.test", name);
        jdbc.update("insert into user_access_scopes (id, user_id, education_unit_id, role, created_at, updated_at)"
                + " values (?, ?, ?, 'lms.instructor', now(), now())", "scope_" + id, id, school);
        jdbc.update("insert into user_roles (user_id, role_id) values (?, 'role_lms_teacher')", id);
    }

    protected String punch(String tenant, String school, String user, String direction, Instant at, String status) {
        String id = UUID.randomUUID().toString();
        jdbc.update("insert into tk_punches (id, tenant_id, school_id, code, user_id, work_date, direction, server_time,"
                + " status, idempotency_key) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", id, tenant, school,
                "CC-" + id.substring(0, 12), user, java.sql.Date.valueOf(at.atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
                        .toLocalDate()), direction, java.sql.Timestamp.from(at), status, id);
        return id;
    }

    protected void day(String tenant, String school, String user, LocalDate date, String status, String units,
            int lateMinutes, String leaveKind) {
        jdbc.update("insert into tk_days (id, tenant_id, school_id, user_id, work_date, status, work_units, late_minutes,"
                + " deduct_minutes, leave_kind) values (?, ?, ?, ?, ?, ?, ?::numeric, ?, ?, ?)",
                UUID.randomUUID().toString(), tenant, school, user, java.sql.Date.valueOf(date), status, units,
                lateMinutes, lateMinutes == 0 ? 0 : 15, leaveKind);
    }

    /** A PENDING (or other status) request row written directly (no chain), e.g. to block a period lock. */
    protected String request(String tenant, String school, String user, String type, String leaveKind, LocalDate from,
            LocalDate to, String status) {
        String id = UUID.randomUUID().toString();
        jdbc.update("insert into tk_requests (id, tenant_id, school_id, code, user_id, type, leave_kind, from_date,"
                + " to_date, part, days, status, current_step, submitted_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, 'FULL',"
                + " ?, ?, 1, now())", id, tenant, school, "DT-T-" + id.substring(0, 8), user, type, leaveKind,
                java.sql.Date.valueOf(from), java.sql.Date.valueOf(to), (int) (to.toEpochDay() - from.toEpochDay() + 1),
                status);
        return id;
    }

    /** An approved "giải trình đi muộn" of {@code user} for {@code date}, written directly. */
    protected String approvedLate(String tenant, String school, String user, LocalDate date) {
        String id = UUID.randomUUID().toString();
        jdbc.update("insert into tk_requests (id, tenant_id, school_id, code, user_id, type, work_date, proposed_in, part,"
                + " status, current_step, submitted_at) values (?, ?, ?, ?, ?, 'EXPLANATION', ?, '08:31', 'FULL',"
                + " 'APPROVED', 1, now())", id, tenant, school, "DT-L-" + id.substring(0, 8), user,
                java.sql.Date.valueOf(date));
        return id;
    }
}
