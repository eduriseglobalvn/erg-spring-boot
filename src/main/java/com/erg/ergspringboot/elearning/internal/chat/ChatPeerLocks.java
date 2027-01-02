package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.PeerLockView;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lms.persistence.ScheduleAccessWindow;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who may stop students messaging each other, and where: a teacher in the classes they teach, an admin in any class,
 * school or the whole tenant. A teacher cannot open what an admin locked above the class. What a lock does:
 * {@link ChatAccessPolicy}.
 */
@Service
public class ChatPeerLocks {

    private static final String NO_COUNTS = " null::int class_count, null::int locked_classes,";

    private static final String LOCK_COLUMNS = """
             k.scope_id is not null locked, u.full_name locked_by_name, k.locked_at
            """;

    private static final String CLASS_ROWS = """
            select 'CLASS' scope, c.id scope_id, c.name, e.id school_id, e.name school_name,
                   case when exists (select 1 from chat_peer_locks x where x.tenant_id = c.tenant_id and x.scope = 'TENANT')
                        then 'TENANT'
                        when exists (select 1 from chat_peer_locks x where x.tenant_id = c.tenant_id and x.scope = 'SCHOOL'
                             and x.scope_id = c.school_id) then 'SCHOOL' end locked_above,
            """ + NO_COUNTS + LOCK_COLUMNS + """
            from academic_classes c
            left join education_units e on e.tenant_id = c.tenant_id and e.id = c.school_id
            left join chat_peer_locks k on k.tenant_id = c.tenant_id and k.scope = 'CLASS' and k.scope_id = c.id
            left join users u on u.tenant_id = k.tenant_id and u.id = k.locked_by
            where c.tenant_id = ? and
            """ + ChatAccessPolicy.OPEN_CLASS;

    private static final String SCHOOL_ROWS = """
            select 'SCHOOL' scope, e.id scope_id, e.name, e.id school_id, e.name school_name,
                   case when exists (select 1 from chat_peer_locks x where x.tenant_id = e.tenant_id and x.scope = 'TENANT')
                        then 'TENANT' end locked_above,
                   (select count(*)::int from academic_classes c where c.tenant_id = e.tenant_id and c.school_id = e.id and
            """ + ChatAccessPolicy.OPEN_CLASS + """
            ) class_count, (select count(*)::int from academic_classes c
                     join chat_peer_locks x on x.tenant_id = c.tenant_id and x.scope = 'CLASS' and x.scope_id = c.id
                     where c.tenant_id = e.tenant_id and c.school_id = e.id and
            """ + ChatAccessPolicy.OPEN_CLASS + ") locked_classes," + LOCK_COLUMNS + """
            from education_units e
            left join chat_peer_locks k on k.tenant_id = e.tenant_id and k.scope = 'SCHOOL' and k.scope_id = e.id
            left join users u on u.tenant_id = k.tenant_id and u.id = k.locked_by
            where e.tenant_id = ? and exists (select 1 from academic_classes c
                where c.tenant_id = e.tenant_id and c.school_id = e.id and
            """ + ChatAccessPolicy.OPEN_CLASS + ")";

    private static final String TENANT_ROW = """
            select 'TENANT' scope, t.id scope_id, '' as name, null school_id, null school_name, null locked_above,
            """ + NO_COUNTS + LOCK_COLUMNS + """
            from (select cast(? as varchar) id) t
            left join chat_peer_locks k on k.tenant_id = t.id and k.scope = 'TENANT'
            left join users u on u.tenant_id = k.tenant_id and u.id = k.locked_by
            """;

    private final JdbcTemplate jdbc;

    private final ApplicationEventPublisher events;

    public ChatPeerLocks(JdbcTemplate jdbc, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.events = events;
    }

    /** The classes the actor teaches, locked or not. */
    @Transactional(readOnly = true)
    public List<PeerLockView> ofTeacher(ChatActor actor) {
        String tenantId = actor.tenantId();
        return jdbc.query(CLASS_ROWS + " and " + ChatAccessPolicy.TAUGHT_BY + " order by e.name, c.name",
                ChatPeerLocks::map, tenantId, tenantId, tenantId, tenantId, tenantId, ScheduleAccessWindow.since(),
                actor.userId());
    }

    /** The whole tenant, then every school with an open class, then the classes that are locked. */
    @Transactional(readOnly = true)
    public List<PeerLockView> ofAdmin(ChatActor actor) {
        String tenantId = actor.tenantId();
        List<PeerLockView> rows = new ArrayList<>(jdbc.query(TENANT_ROW, ChatPeerLocks::map, tenantId));
        rows.addAll(jdbc.query(SCHOOL_ROWS + " order by e.name, e.id", ChatPeerLocks::map, tenantId));
        rows.addAll(jdbc.query(CLASS_ROWS + " and k.scope_id is not null order by e.name, c.name", ChatPeerLocks::map,
                tenantId));
        return rows;
    }

    /** Every open class of one school, locked or not. */
    @Transactional(readOnly = true)
    public List<PeerLockView> ofSchool(ChatActor actor, String schoolId) {
        return jdbc.query(CLASS_ROWS + " and c.school_id = ? order by c.name, c.id", ChatPeerLocks::map, actor.tenantId(),
                schoolId);
    }

    @Transactional
    public void set(ChatActor actor, boolean admin, String scope, String scopeId, boolean locked) {
        String tenantId = actor.tenantId();
        String id = "TENANT".equals(scope) ? tenantId : scopeId;
        boolean known = switch (scope == null ? "" : scope) {
            case "TENANT" -> admin;
            case "SCHOOL" -> admin && exists("select 1 from education_units where tenant_id = ? and id = ?", tenantId, id);
            case "CLASS" -> admin
                    ? exists("select 1 from academic_classes where tenant_id = ? and id = ?", tenantId, id)
                    : ofTeacher(actor).stream().anyMatch(row -> row.scopeId().equals(id));
            default -> throw new BadRequestException("scope must be CLASS, SCHOOL or TENANT.");
        };
        if (!known) throw new ForbiddenException("You may not lock chat here.");
        if (locked) {
            jdbc.update("insert into chat_peer_locks (tenant_id, scope, scope_id, locked_by) values (?, ?, ?, ?)"
                    + " on conflict do nothing", tenantId, scope, id, actor.userId());
        } else {
            jdbc.update("delete from chat_peer_locks where tenant_id = ? and scope = ? and scope_id = ?",
                    tenantId, scope, id);
        }
        events.publishEvent(new ChatPeerLockChanged(tenantId, admin ? null : actor.userId()));
    }

    private boolean exists(String sql, Object... args) {
        return !jdbc.queryForList(sql, args).isEmpty();
    }

    private static PeerLockView map(ResultSet rs, int row) throws SQLException {
        OffsetDateTime at = rs.getObject("locked_at", OffsetDateTime.class);
        return new PeerLockView(rs.getString("scope"), rs.getString("scope_id"), rs.getString("name"),
                rs.getString("school_id"), rs.getString("school_name"), rs.getBoolean("locked"),
                rs.getString("locked_by_name"), at == null ? null : at.toInstant(), rs.getString("locked_above"),
                rs.getObject("class_count", Integer.class), rs.getObject("locked_classes", Integer.class));
    }
}
