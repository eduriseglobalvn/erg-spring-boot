package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.ElearningNotice;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MemberLockView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportPersonView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SanctionView;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.utils.IdGenerator;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What happens to a student whose message broke the rules (owner decision 02/01/2027): a reminder, then a lock of their
 * own chat for 1, 3 or 7 days, or until it is lifted. The system only suggests the step; a person decides. Whoever
 * manages e-learning may do everything; the homeroom teacher of the student up to 7 days; other support staff may only
 * close a report. A locked student may not write in class rooms and groups ({@link ChatAccessPolicy}), but still to
 * teachers and IT. Who may see a report at all: {@link ChatModerationService}.
 */
@Service
public class ChatSanctions {

    /** Sanction {@code x} is a lock in force. */
    static final String ACTIVE = "(x.kind = 'LOCK' and x.lifted_at is null and (x.locked_until is null or x.locked_until > now()))";

    private static final String DISMISS = "DISMISS";
    private static final String REMIND = "REMIND";
    private static final String LOCK = "LOCK";
    private static final String LOCK_OPEN = "LOCK_OPEN";
    private static final Set<Integer> DAYS = Set.of(1, 3, 7);
    private static final int MAX_NOTE = 500;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private static final String SELECT = """
            select x.*, %s active, coalesce(u.full_name, '') person_name, k.class_label, k.school_name, k.homeroom_id,
                   coalesce(b.full_name, '') created_by_name, l.full_name lifted_by_name,
                   (select count(*) from chat_sanctions o where o.tenant_id = x.tenant_id and o.user_id = x.user_id
                      and o.kind <> 'DISMISS' and (o.created_at, o.id) <= (x.created_at, x.id)) offence_no
            from chat_sanctions x
            left join users u on u.tenant_id = x.tenant_id and u.id = x.user_id
            left join users b on b.tenant_id = x.tenant_id and b.id = x.created_by
            left join users l on l.tenant_id = x.tenant_id and l.id = x.lifted_by
            left join lateral (select c.name class_label, e.name school_name, c.homeroom_teacher_id homeroom_id
              from lms_students s
              join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
              left join education_units e on e.tenant_id = c.tenant_id and e.id = c.school_id
              where s.tenant_id = x.tenant_id and s.auth_user_id = x.user_id order by s.id limit 1) k on true
            where x.tenant_id = :tenantId
            """.formatted(ACTIVE);

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final ChatAccessPolicy policy;
    private final ApplicationEventPublisher events;

    public ChatSanctions(JdbcTemplate jdbc, ChatAccessPolicy policy, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbc);
        this.policy = policy;
        this.events = events;
    }

    record Step(String action, Integer days) { }

    /** What the actor may do about a message of {@code senderId}, given that they may see its report. */
    List<String> allowed(ChatActor actor, String senderId) {
        if (!policy.isStudent(actor.tenantId(), senderId)) return List.of(DISMISS);
        if (actor.manager()) return List.of(DISMISS, REMIND, LOCK, LOCK_OPEN);
        return homeroomOf(actor.tenantId(), senderId).contains(actor.userId())
                ? List.of(DISMISS, REMIND, LOCK) : List.of(DISMISS);
    }

    /** First time a reminder, then 1 day, 7 days, and from the fourth on until lifted; as far as the actor may go. */
    static Step suggest(List<String> allowed, Integer offenceNo) {
        if (offenceNo == null || !allowed.contains(LOCK)) return new Step(DISMISS, null);
        if (offenceNo <= 1) return new Step(REMIND, null);
        if (offenceNo == 2) return new Step(LOCK, 1);
        return offenceNo == 3 || !allowed.contains(LOCK_OPEN) ? new Step(LOCK, 7) : new Step(LOCK_OPEN, null);
    }

    /** Reminders and locks so far, for those of {@code userIds} who are students. */
    Map<String, Integer> offences(String tenantId, Set<String> userIds) {
        Map<String, Integer> offences = new HashMap<>();
        if (userIds.isEmpty()) return offences;
        namedJdbc.query("""
                select s.auth_user_id, (select count(*) from chat_sanctions x where x.tenant_id = s.tenant_id
                         and x.user_id = s.auth_user_id and x.kind <> 'DISMISS') times
                from lms_students s where s.tenant_id = :tenantId and s.auth_user_id in (:ids)
                """, new MapSqlParameterSource("tenantId", tenantId).addValue("ids", userIds),
                rs -> { offences.put(rs.getString(1), rs.getInt(2)); });
        return offences;
    }

    int reportsOf(String tenantId, String messageId) {
        return jdbc.queryForObject("select count(distinct reporter_id) from chat_message_reports"
                + " where tenant_id = ? and message_id = ?", Integer.class, tenantId, messageId);
    }

    /** The homeroom teacher of a student's class; null without one. */
    String homeroomName(String tenantId, String userId) {
        return homeroomOf(tenantId, userId).stream().findFirst().flatMap(id -> jdbc.queryForList(
                "select full_name from users where tenant_id = ? and id = ?", String.class, tenantId, id).stream()
                .findFirst()).orElse(null);
    }

    List<SanctionView> historyOf(ChatActor actor, String userId) {
        return namedJdbc.query(SELECT + " and x.user_id = :person order by x.created_at desc, x.id desc limit 10",
                params(actor).addValue("person", userId), (rs, row) -> map(actor, rs));
    }

    /** The locks in force, or the newest 100 of everything done: all of them for support staff, else the homeroom's own. */
    @Transactional(readOnly = true)
    public List<SanctionView> list(ChatActor actor, boolean activeOnly) {
        if (!actor.supportStaff() && !policy.isHomeroomTeacher(actor.tenantId(), actor.userId())) {
            throw new ForbiddenException("You may not read chat sanctions.");
        }
        return namedJdbc.query(SELECT + (activeOnly ? " and " + ACTIVE : "")
                + (actor.supportStaff() ? "" : " and k.homeroom_id = :userId")
                + " order by x.created_at desc, x.id desc limit " + (activeOnly ? 500 : 100),
                params(actor), (rs, row) -> map(actor, rs));
    }

    /** The lock that keeps a student out the longest; null when there is none. */
    static MemberLockView lockOf(JdbcTemplate jdbc, String tenantId, String userId) {
        return jdbc.query("select x.locked_until, x.note from chat_sanctions x where x.tenant_id = ? and x.user_id = ? and "
                + ACTIVE + " order by x.locked_until desc nulls first limit 1",
                (rs, row) -> new MemberLockView(instant(rs, "locked_until"), rs.getString("note")), tenantId, userId)
                .stream().findFirst().orElse(null);
    }

    /** Settles every open report of a message. A REMIND or a lock also hides the message and tells the student. */
    void apply(ChatActor actor, String messageId, String reason, String action, Integer days, String note) {
        String tenantId = actor.tenantId();
        Reported message = jdbc.queryForObject("select conversation_id, sender_id, created_at from chat_messages"
                + " where tenant_id = ? and id = ?", (rs, row) -> new Reported(rs.getString(1), rs.getString(2),
                        instant(rs, "created_at")), tenantId, messageId);
        if (!allowed(actor, message.senderId()).contains(action)) {
            throw new ForbiddenException("You may not do this about the report.");
        }
        if (LOCK.equals(action) ? days == null || !DAYS.contains(days) : days != null) {
            throw new BadRequestException("days must be 1, 3 or 7 for LOCK and empty otherwise.");
        }
        String words = note == null ? "" : note.strip();
        if (words.length() > MAX_NOTE) throw new BadRequestException("note exceeds " + MAX_NOTE + " characters.");
        List<String> open = jdbc.queryForList("select id from chat_message_reports where tenant_id = ? and message_id = ?"
                + " and resolved_at is null order by id for update", String.class, tenantId, messageId);
        if (open.isEmpty()) throw new BadRequestException("CHAT_REPORT_HANDLED");
        jdbc.update("update chat_message_reports set resolved_by = ?, resolved_at = now()"
                + " where tenant_id = ? and message_id = ? and resolved_at is null", actor.userId(), tenantId, messageId);

        OffsetDateTime until = days == null ? null : OffsetDateTime.now().plusDays(days);
        String kind = LOCK_OPEN.equals(action) ? LOCK : action;
        jdbc.update("""
                insert into chat_sanctions (tenant_id, id, user_id, report_id, message_id, kind, days, locked_until, reason,
                                            note, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, IdGenerator.newId(), message.senderId(), open.getFirst(), messageId, kind, days, until,
                reason, words, actor.userId());
        if (DISMISS.equals(kind)) return;
        if (jdbc.update("update chat_messages set hidden_at = now() where tenant_id = ? and id = ? and hidden_at is null",
                tenantId, messageId) == 1) {
            events.publishEvent(new ChatMessageHidden(tenantId, message.conversationId(), messageId));
        }
        if (LOCK.equals(kind)) events.publishEvent(new ChatStudentLockChanged(tenantId, message.senderId()));
        tell(actor, message, messageId, kind, until, words);
    }

    /** An admin lifts any lock, a homeroom teacher the ones they set. Lifting twice does nothing. */
    @Transactional
    public void lift(ChatActor actor, String sanctionId) {
        SanctionView lock = namedJdbc.query(SELECT + " and x.id = :id", params(actor).addValue("id", sanctionId),
                        (rs, row) -> map(actor, rs)).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Chat lock was not found."));
        if (!lock.active()) return;
        if (!lock.canLift()) throw new ForbiddenException("You may not lift this chat lock.");
        if (jdbc.update("update chat_sanctions set lifted_by = ?, lifted_at = now()"
                + " where tenant_id = ? and id = ? and lifted_at is null", actor.userId(), actor.tenantId(), sanctionId) == 0) {
            return;
        }
        String student = lock.person().userId();
        events.publishEvent(new ChatStudentLockChanged(actor.tenantId(), student));
        if (lockOf(jdbc, actor.tenantId(), student) != null) return; // another lock still holds
        notice(actor, student, "elearning", "Em đã được mở chat", "Em nhắn lại được trong phòng lớp và nhóm.",
                "/student?tab=messages", sanctionId);
    }

    /** The student without who reported them, and their homeroom teacher unless they did it themself. */
    private void tell(ChatActor actor, Reported message, String messageId, String kind, OffsetDateTime until, String note) {
        String tenantId = actor.tenantId();
        String student = message.senderId();
        String end = until == null ? "đến khi được mở lại" : "đến " + WHEN.format(until);
        boolean locked = LOCK.equals(kind);
        notice(actor, student, "elearning", locked ? "Em bị khoá chat " + end : "Nhắc nhở về tin nhắn của em",
                "Tin em gửi lúc " + WHEN.format(message.createdAt()) + " đã bị ẩn vì vi phạm quy định chat."
                        + (locked ? " Em vẫn nhắn riêng được cho giáo viên và IT." : "")
                        + (note.isEmpty() ? "" : " Lời nhắn: " + note),
                "/student?tab=messages&conversation=" + message.conversationId(), messageId);
        String name = jdbc.queryForObject("select coalesce(max(full_name), '') from users where tenant_id = ? and id = ?",
                String.class, tenantId, student);
        homeroomOf(tenantId, student).stream().filter(id -> !id.equals(actor.userId())).forEach(id ->
                notice(actor, id, "lms", name + (locked ? " bị khoá chat " + end : " được nhắc nhở vì tin nhắn"),
                        "Học sinh lớp chủ nhiệm của bạn có tin nhắn vi phạm đã được xử lý.",
                        "/teacher/reported-messages?tab=history", messageId));
    }

    private void notice(ChatActor actor, String to, String portal, String title, String text, String url, String sourceId) {
        events.publishEvent(new ElearningNotice("chat:" + IdGenerator.newId(), actor.tenantId(), "CHAT_SANCTION",
                "chat_sanction", sourceId, title, text, actor.userId(), List.of(to), portal, url));
    }

    private Set<String> homeroomOf(String tenantId, String userId) {
        return jdbc.queryForList("select academic_class_id from lms_students where tenant_id = ? and auth_user_id = ?"
                        + " and academic_class_id is not null order by id limit 1", String.class, tenantId, userId).stream()
                .findFirst().map(classId -> policy.homeroomTeacherIds(tenantId, classId)).orElse(Set.of());
    }

    private static MapSqlParameterSource params(ChatActor actor) {
        return new MapSqlParameterSource("tenantId", actor.tenantId()).addValue("userId", actor.userId());
    }

    private static SanctionView map(ChatActor actor, ResultSet rs) throws SQLException {
        boolean active = rs.getBoolean("active");
        String kind = rs.getString("kind");
        boolean mine = actor.userId().equals(rs.getString("created_by")) && actor.userId().equals(rs.getString("homeroom_id"));
        return new SanctionView(rs.getString("id"), new ReportPersonView(rs.getString("user_id"), rs.getString("person_name"),
                rs.getString("class_label"), rs.getString("school_name")), kind, rs.getObject("days", Integer.class),
                rs.getString("reason"), rs.getString("note"), DISMISS.equals(kind) ? null : rs.getInt("offence_no"),
                instant(rs, "created_at"), rs.getString("created_by_name"), instant(rs, "locked_until"), active,
                instant(rs, "lifted_at"), rs.getString("lifted_by_name"), active && (actor.manager() || mine));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
        return at == null ? null : at.toInstant();
    }

    private record Reported(String conversationId, String senderId, Instant createdAt) { }
}
