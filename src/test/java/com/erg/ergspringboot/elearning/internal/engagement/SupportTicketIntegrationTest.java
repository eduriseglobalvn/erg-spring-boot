package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import com.erg.ergspringboot.elearning.ElearningNotice;
import com.erg.ergspringboot.elearning.internal.engagement.SupportTicketService.Actor;
import com.erg.ergspringboot.elearning.internal.engagement.SupportTicketService.Ticket;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V240 "Hỏi hệ thống": a teacher asks, the staff are noticed, answer and close; nobody else reads the ticket. */
@Testcontainers(disabledWithoutDocker = true)
class SupportTicketIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_support").withUsername("erg_owner").withPassword("erg_owner");

    private static JdbcTemplate jdbc;
    private static String tenantId;
    private static String classId;

    private final ClassLeaderboardService classes = mock(ClassLeaderboardService.class);
    private final UserRepository users = mock(UserRepository.class);
    private final List<ElearningNotice> notices = new ArrayList<>();
    private final SupportTicketService service =
            new SupportTicketService(classes, users, jdbc, event -> notices.add((ElearningNotice) event));

    private final Actor teacher = new Actor(tenantId, "usr_st_teacher", false, false);
    private final Actor other = new Actor(tenantId, "usr_st_other", false, false);
    private final Actor staff = new Actor(tenantId, "usr_st_staff", true, false);

    @BeforeAll
    static void migrate() {
        Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres").configuration(FlywayConfig.SESSION_LEVEL_LOCK).load().migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        Map<String, Object> row = jdbc.queryForMap("select id, tenant_id from academic_classes order by id limit 1");
        classId = (String) row.get("id");
        tenantId = (String) row.get("tenant_id");
    }

    @Test
    void teacherAsksStaffAnswerAndCloseAndAFollowUpReopens() {
        when(users.findActiveUserIdsHoldingPermission(eq(tenantId), eq("support.ticket.manage"), any())).thenReturn(List.of("usr_st_staff"));
        when(users.findActiveUserIdsHoldingRole(tenantId, "system.super_admin")).thenReturn(List.of("usr_st_admin", "usr_st_staff"));

        Ticket asked = service.create(teacher, "XP", " Minh Anh thiếu 20 XP ", classId, null, null);

        assertThat(asked.body()).isEqualTo("Minh Anh thiếu 20 XP");
        assertThat(asked.status()).isEqualTo("OPEN");
        assertThat(asked.className()).isNotBlank();
        assertThat(notices.getLast().recipientUserIds()).containsExactly("usr_st_admin", "usr_st_staff");
        assertThat(notices.getLast().portal()).isEqualTo("lcms");

        Ticket answered = service.reply(staff, asked.id(), "Đã kiểm tra");
        assertThat(answered.replies()).singleElement().satisfies(reply -> assertThat(reply.fromStaff()).isTrue());
        assertThat(notices.getLast().recipientUserIds()).containsExactly("usr_st_teacher");
        assertThat(notices.getLast().portal()).isEqualTo("lms");

        assertThat(service.setDone(staff, asked.id(), true).status()).isEqualTo("DONE");
        assertThat(service.setDone(staff, asked.id(), true).handledAt()).isNotNull();
        Ticket reopened = service.reply(teacher, asked.id(), "Vẫn thiếu");
        assertThat(reopened.status()).isEqualTo("OPEN");
        assertThat(reopened.handledAt()).isNull();
        assertThat(reopened.replies()).extracting(SupportTicketService.Reply::fromStaff).containsExactly(true, false);
        assertThat(service.list(staff, false)).extracting(Ticket::id).contains(asked.id());
        assertThat(service.list(teacher, true)).extracting(Ticket::id).contains(asked.id());
    }

    @Test
    void anotherTeacherNeitherReadsNorAnswersNorClosesIt() {
        String id = service.create(teacher, "HOW_TO", "Giao bài thế nào?", null, null, null).id();
        assertThat(notices).isEmpty();
        assertThat(service.list(other, true)).isEmpty();
        assertThatThrownBy(() -> service.list(other, false)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.reply(other, id, "x")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.setDone(teacher, id, true)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void rejectsAStudentOrAssignmentOutsideTheClass() {
        assertThatThrownBy(() -> service.create(teacher, "XP", "x", null, "s1", null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.create(teacher, "XP", "x", classId, null, "no-such-assignment")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.create(teacher, "OTHER", "x", null, null, null)).isInstanceOf(BadRequestException.class);
        when(classes.requireMember(any(), eq(classId), eq("stranger"))).thenThrow(new ForbiddenException("not a member"));
        assertThatThrownBy(() -> service.create(teacher, "XP", "x", classId, "stranger", null)).isInstanceOf(ForbiddenException.class);
    }
}
