package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.ElearningNotice;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Hỏi hệ thống": a teacher asks how something works or reports wrong XP or a bug, optionally about one student and
 * assignment; the holders of {@link #MANAGE} (and the super admins) are notified, answer and close it.
 */
@Service
public class SupportTicketService {

    public static final String MANAGE = "support.ticket.manage";

    private static final Set<String> KINDS = Set.of("HOW_TO", "XP", "BUG");
    private static final int BODY_MAX = 4000;
    // shortcut: the newest 100 tickets only, add paging when the staff page needs older ones
    private static final int LIST_LIMIT = 100;

    private static final String SELECT = """
            select t.id, t.kind, t.body, t.status, t.created_by, t.class_id, t.student_id, t.assignment_id, t.created_at, t.updated_at,
                   t.handled_at, cu.full_name created_by_name, hu.full_name handled_by_name, c.name class_name, s.full_name student_name,
                   a.title assignment_title
            from support_ticket t
            left join users cu on cu.tenant_id = t.tenant_id and cu.id = t.created_by
            left join users hu on hu.tenant_id = t.tenant_id and hu.id = t.handled_by
            left join academic_classes c on c.tenant_id = t.tenant_id and c.id = t.class_id
            left join lms_students s on s.tenant_id = t.tenant_id and s.id = t.student_id
            left join lms_assignments a on a.tenant_id = t.tenant_id and a.id = t.assignment_id
            where t.tenant_id = :tenantId
            """;

    private final ClassLeaderboardService classes;
    private final UserRepository users;
    private final NamedParameterJdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    public SupportTicketService(ClassLeaderboardService classes, UserRepository users, JdbcTemplate jdbc, ApplicationEventPublisher events) {
        this.classes = classes;
        this.users = users;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.events = events;
    }

    /** {@code mine}: the actor's own tickets; else every ticket of the tenant, staff only. */
    @Transactional(readOnly = true)
    public List<Ticket> list(Actor actor, boolean mine) {
        if (!mine && !actor.staff()) throw new ForbiddenException("Only the system staff read every support ticket.");
        return tickets(actor, (mine ? " and t.created_by = :userId" : "") + " order by t.updated_at desc, t.id limit " + LIST_LIMIT, null);
    }

    @Transactional
    public Ticket create(Actor actor, String kind, String body, String classId, String studentId, String assignmentId) {
        if (kind == null || !KINDS.contains(kind)) throw new BadRequestException("kind must be HOW_TO, XP or BUG.");
        String text = requireBody(body);
        String aClass = blank(classId);
        String aStudent = blank(studentId);
        String anAssignment = blank(assignmentId);
        requireContext(actor, aClass, aStudent, anAssignment);
        String id = IdGenerator.newId();
        jdbc.update("""
                insert into support_ticket (tenant_id, id, created_by, kind, body, class_id, student_id, assignment_id)
                values (:tenantId, :id, :userId, :kind, :body, :classId, :studentId, :assignmentId)
                """, params(actor).addValue("id", id).addValue("kind", kind).addValue("body", text).addValue("classId", aClass)
                .addValue("studentId", aStudent).addValue("assignmentId", anAssignment));
        Ticket ticket = require(actor, id);
        notifyStaff(actor, ticket, "Giáo viên cần hỗ trợ: " + kindLabel(kind), text);
        return ticket;
    }

    /** A reply from the author of a closed ticket opens it again. */
    @Transactional
    public Ticket reply(Actor actor, String ticketId, String body) {
        String text = requireBody(body);
        Ticket ticket = require(actor, ticketId);
        boolean author = ticket.createdById().equals(actor.userId());
        jdbc.update("""
                insert into support_ticket_reply (tenant_id, id, ticket_id, sender_id, body) values (:tenantId, :replyId, :id, :userId, :body)
                """, params(actor).addValue("replyId", IdGenerator.newId()).addValue("id", ticket.id()).addValue("body", text));
        jdbc.update("update support_ticket set updated_at = now()" + (author ? ", status = 'OPEN', handled_by = null, handled_at = null" : "")
                + " where tenant_id = :tenantId and id = :id", params(actor).addValue("id", ticket.id()));
        if (author) notifyStaff(actor, ticket, "Giáo viên nhắn thêm: " + kindLabel(ticket.kind()), text);
        else notifyAuthor(actor, ticket, "Hệ thống đã trả lời câu hỏi của bạn", text);
        return require(actor, ticket.id());
    }

    @Transactional
    public Ticket setDone(Actor actor, String ticketId, boolean done) {
        if (!actor.staff()) throw new ForbiddenException("Only the system staff close a support ticket.");
        Ticket ticket = require(actor, ticketId);
        if (done == "DONE".equals(ticket.status())) return ticket;
        jdbc.update("""
                update support_ticket set status = :status, handled_by = :handledBy, handled_at = case when :done then now() end, updated_at = now()
                where tenant_id = :tenantId and id = :id
                """, params(actor).addValue("id", ticket.id()).addValue("status", done ? "DONE" : "OPEN").addValue("done", done)
                .addValue("handledBy", done ? actor.userId() : null));
        if (done && !ticket.createdById().equals(actor.userId())) notifyAuthor(actor, ticket, "Yêu cầu hỗ trợ đã được xử lý", ticket.body());
        return require(actor, ticket.id());
    }

    /** The class must be one the teacher may open, the student its member and the assignment given to that class or that student. */
    private void requireContext(Actor actor, String classId, String studentId, String assignmentId) {
        if (classId == null) {
            if (studentId != null || assignmentId != null) throw new BadRequestException("classId is required with a student or an assignment.");
            return;
        }
        classes.requireMember(new ClassLeaderboardService.Manager(actor.tenantId(), actor.userId(), actor.tenantWide()), classId, studentId);
        if (assignmentId == null) return;
        Integer found = jdbc.queryForObject("""
                select count(*) from lms_assignments a where a.tenant_id = :tenantId and a.id = :assignmentId
                  -- a student who changed class keeps the XP of the old class's assignments
                  and (a.academic_class_id = :classId or exists (select 1 from student_rank_lp_change c
                       where c.tenant_id = a.tenant_id and c.assignment_id = a.id and c.student_id = :studentId))
                """, params(actor).addValue("assignmentId", assignmentId).addValue("classId", classId).addValue("studentId", studentId), Integer.class);
        if (found == null || found == 0) throw new BadRequestException("The assignment does not belong to the class.");
    }

    private Ticket require(Actor actor, String ticketId) {
        Ticket ticket = ticketId == null ? null
                : tickets(actor, " and t.id = :ticketId", ticketId.trim()).stream().findFirst().orElse(null);
        // Someone else's ticket answers like a missing one.
        if (ticket == null || (!actor.staff() && !ticket.createdById().equals(actor.userId()))) {
            throw new ResourceNotFoundException("Support ticket was not found.");
        }
        return ticket;
    }

    private List<Ticket> tickets(Actor actor, String where, String ticketId) {
        Map<String, List<Reply>> replies = new HashMap<>();
        List<Ticket> found = jdbc.query(SELECT + where, params(actor).addValue("ticketId", ticketId), (rs, row) -> new Ticket(
                rs.getString("id"), rs.getString("kind"), rs.getString("body"), rs.getString("status"), rs.getString("created_by"),
                rs.getString("created_by_name"), rs.getString("class_id"), rs.getString("class_name"), rs.getString("student_id"),
                rs.getString("student_name"), rs.getString("assignment_id"), rs.getString("assignment_title"),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class),
                rs.getString("handled_by_name"), rs.getObject("handled_at", OffsetDateTime.class),
                replies.computeIfAbsent(rs.getString("id"), key -> new ArrayList<>())));
        if (found.isEmpty()) return found;
        jdbc.query("""
                select r.id, r.ticket_id, r.sender_id, r.body, r.created_at, u.full_name, r.sender_id <> t.created_by from_staff
                from support_ticket_reply r
                join support_ticket t on t.tenant_id = r.tenant_id and t.id = r.ticket_id
                left join users u on u.tenant_id = r.tenant_id and u.id = r.sender_id
                where r.tenant_id = :tenantId and r.ticket_id in (:ids) order by r.created_at, r.id
                """, params(actor).addValue("ids", replies.keySet()), rs -> {
                    replies.get(rs.getString("ticket_id")).add(new Reply(rs.getString("id"), rs.getString("full_name"),
                            rs.getBoolean("from_staff"), rs.getString("body"), rs.getObject("created_at", OffsetDateTime.class)));
                });
        return found;
    }

    private void notifyStaff(Actor actor, Ticket ticket, String title, String text) {
        Set<String> staff = new TreeSet<>(users.findActiveUserIdsHoldingPermission(actor.tenantId(), MANAGE,
                LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))));
        // The super admins hold "*", which the permission lookup does not expand.
        staff.addAll(users.findActiveUserIdsHoldingRole(actor.tenantId(), "system.super_admin"));
        staff.remove(actor.userId());
        publish(actor, ticket, "SUPPORT_TICKET", title, text, List.copyOf(staff), "lcms", "/admin/support");
    }

    private void notifyAuthor(Actor actor, Ticket ticket, String title, String text) {
        publish(actor, ticket, "SUPPORT_TICKET_ANSWERED", title, text, List.of(ticket.createdById()), "lms", "/teacher/discussion?view=support");
    }

    private void publish(Actor actor, Ticket ticket, String type, String title, String text, List<String> to, String portal, String url) {
        if (to.isEmpty()) return;
        events.publishEvent(new ElearningNotice("support-ticket:" + IdGenerator.newId(), actor.tenantId(), type, "support_ticket", ticket.id(),
                title, text.length() > 140 ? text.substring(0, 140) : text, actor.userId(), to, portal, url));
    }

    private static String kindLabel(String kind) {
        return switch (kind) {
            case "XP" -> "sai điểm hoặc XP";
            case "BUG" -> "báo lỗi";
            default -> "cách dùng";
        };
    }

    private static String requireBody(String body) {
        String text = blank(body);
        if (text == null) throw new BadRequestException("body is required.");
        if (text.length() > BODY_MAX) throw new BadRequestException("body exceeds " + BODY_MAX + " characters.");
        return text;
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static MapSqlParameterSource params(Actor actor) {
        return new MapSqlParameterSource("tenantId", actor.tenantId()).addValue("userId", actor.userId());
    }

    /** {@code staff}: answers every ticket; {@code tenantWide}: may attach a student of any class. */
    public record Actor(String tenantId, String userId, boolean staff, boolean tenantWide) { }

    public record Ticket(String id, String kind, String body, String status, String createdById, String createdByName, String classId,
                         String className, String studentId, String studentName, String assignmentId, String assignmentTitle,
                         OffsetDateTime createdAt, OffsetDateTime updatedAt, String handledByName, OffsetDateTime handledAt,
                         List<Reply> replies) { }

    public record Reply(String id, String senderName, boolean fromStaff, String body, OffsetDateTime createdAt) { }
}
