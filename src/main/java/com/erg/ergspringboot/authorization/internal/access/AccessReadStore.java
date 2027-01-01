package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.platform.security.ExternalAccounts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Reads grants of every origin as one shape: scoped assignments, roles held through the older {@code user_roles}
 * table, and group grants. Every statement is filtered by tenant on top of RLS.
 */
@Component
class AccessReadStore {

    /** Prefix of the id given to a role held through {@code user_roles}, which has no row id of its own. */
    static final String LEGACY_PREFIX = "direct_";

    record GrantRow(String id, String principalType, String principalId, String principalName, String roleId,
                    String roleName, String scopeType, String scopeId, String scopeLabel, OffsetDateTime expiresAt,
                    String grantedBy, String grantedByName, OffsetDateTime grantedAt, OffsetDateTime revokedAt,
                    String reason) {
    }

    record PersonRow(String id, String fullName, String email, String accountType, String status,
                     OffsetDateTime lastLoginAt) {
    }

    record GrantFilter(String id, String principalType, Collection<String> principalIds, String roleId, String status,
                       Integer expiringWithinDays) {

        static GrantFilter ofUsers(Collection<String> userIds) {
            return new GrantFilter(null, "USER", userIds, null, "ACTIVE", null);
        }

        static GrantFilter ofGroups(Collection<String> groupIds) {
            return new GrantFilter(null, "GROUP", groupIds, null, "ACTIVE", null);
        }

        static GrantFilter ofId(String id) {
            return new GrantFilter(id, null, null, null, null, null);
        }
    }

    /** SYSTEM and ORGANIZATION are older scope names: without a unit they mean the whole tenant. */
    private static final String GRANTS = """
            select a.id, 'USER' as principal_type, a.user_id as principal_id, a.role_id,
                   case when a.scope_type = 'TENANT' or a.scope_id is null then 'TENANT'
                        when a.scope_type in ('SYSTEM', 'ORGANIZATION') then 'CENTER' else a.scope_type end as scope_type,
                   case when a.scope_type = 'TENANT' then null else a.scope_id end as scope_id,
                   a.expires_at, a.assigned_by as granted_by, a.created_at as granted_at, a.revoked_at,
                   coalesce(n.reason, a.revoke_reason) as reason, cast(null as text) as units
            from user_role_assignments a
            left join iam_grant_notes n on n.assignment_id = a.id and n.tenant_id = :tenant
            where a.tenant_id = :tenant
            union all
            select 'direct_' || r.user_id || '_' || r.role_id, 'USER', r.user_id, r.role_id, 'TENANT', null,
                   null, null, u.created_at, null, null,
                   (select string_agg(e.name, ', ' order by e.name) from user_access_scopes s
                    join education_units e on e.id = s.education_unit_id and e.tenant_id = :tenant
                    where s.user_id = r.user_id and lower(coalesce(e.type, '')) <> 'system')
            from user_roles r join users u on u.id = r.user_id and u.tenant_id = :tenant
            union all
            select g.id, 'GROUP', g.group_id, g.role_id, g.scope_type, g.scope_id, g.expires_at, g.granted_by,
                   g.created_at, g.revoked_at, coalesce(g.grant_reason, g.revoke_reason), null
            from iam_group_grants g where g.tenant_id = :tenant
            """;

    /** Every active grant with the person it reaches: direct ones and one row per member of a group. */
    private static final String REACHED = "select g.id, g.role_id, g.scope_type, g.scope_id, g.expires_at,"
            + " coalesce(m.user_id, g.principal_id) as user_id from (" + GRANTS + ") g"
            + " left join iam_group_members m on g.principal_type = 'GROUP' and m.group_id = g.principal_id and m.tenant_id = :tenant"
            + " where g.revoked_at is null and (g.expires_at is null or g.expires_at > :now)"
            + " and (g.principal_type = 'USER' or m.user_id is not null)";

    private static final String LIVE_USER = " u.tenant_id = :tenant and coalesce(u.status, 'ACTIVE') <> 'DELETED'";

    private final NamedParameterJdbcTemplate jdbc;

    AccessReadStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<GrantRow> grants(String tenantId, GrantFilter filter, int offset, int limit) {
        MapSqlParameterSource params = params(tenantId, filter).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select g.*, coalesce(u.full_name, u.email, gr.name) as principal_name, r.name as role_name,
                       by_user.full_name as granted_by_name,
                       coalesce(e.name, case when s.name is null then c.name else c.name || ' · ' || s.name end, g.units)
                           as scope_label
                from (
                """ + GRANTS + ") g" + """
                 join roles r on r.id = g.role_id
                left join users u on g.principal_type = 'USER' and u.id = g.principal_id and u.tenant_id = :tenant
                left join iam_groups gr on g.principal_type = 'GROUP' and gr.id = g.principal_id and gr.tenant_id = :tenant
                left join users by_user on by_user.id = g.granted_by and by_user.tenant_id = :tenant
                left join education_units e on g.scope_type in ('CENTER', 'SCHOOL') and e.id = g.scope_id
                    and e.tenant_id = :tenant
                left join academic_classes c on g.scope_type = 'CLASS' and c.id = g.scope_id and c.tenant_id = :tenant
                left join education_units s on s.id = c.school_id and s.tenant_id = :tenant
                """ + where(filter) + " order by g.granted_at desc nulls last, g.id offset :offset limit :limit",
                params, AccessReadStore::grant);
    }

    long countGrants(String tenantId, GrantFilter filter) {
        Long count = jdbc.queryForObject("select count(*) from (" + GRANTS + ") g" + where(filter),
                params(tenantId, filter), Long.class);
        return count == null ? 0 : count;
    }

    Optional<GrantRow> grant(String tenantId, String id) {
        return grants(tenantId, GrantFilter.ofId(id), 0, 1).stream().findFirst();
    }

    /** Role id to the number of people who hold it now, directly or through a group. */
    Map<String, Integer> holders(String tenantId) {
        Map<String, Integer> counts = new HashMap<>();
        jdbc.query("select x.role_id, count(distinct x.user_id) as people from (" + REACHED + ") x join users u on u.id = x.user_id"
                        + " where" + LIVE_USER + " group by x.role_id", now(tenantId),
                row -> { counts.put(row.getString("role_id"), row.getInt("people")); });
        return counts;
    }

    List<String> holderIds(String tenantId, String roleId) {
        return jdbc.queryForList("select distinct x.user_id from (" + REACHED + ") x join users u on u.id = x.user_id"
                        + " where x.role_id = :role and" + LIVE_USER + " order by x.user_id",
                now(tenantId).addValue("role", roleId), String.class);
    }

    /** Whether someone outside the company holds the role now, directly or through a group. */
    boolean heldByExternal(String tenantId, String roleId) {
        List<String> holders = holderIds(tenantId, roleId);
        return people(tenantId, holders).stream().anyMatch(person -> ExternalAccounts.isExternal(person.accountType()));
    }

    /**
     * People who would still hold the role if the grants in {@code withoutGrants}, and the group memberships of
     * {@code withoutMember} in {@code withoutGroup}, were gone. Only sign-in-able accounts and grants that do not run
     * out count: the last administrator must not disappear by itself one night.
     */
    int lastingHolders(String tenantId, String roleId, Collection<String> withoutGrants, String withoutGroup,
            String withoutMember) {
        MapSqlParameterSource params = now(tenantId).addValue("role", roleId)
                .addValue("grants", withoutGrants.isEmpty() ? List.of("") : withoutGrants)
                .addValue("group", withoutGroup).addValue("member", withoutMember);
        Integer count = jdbc.queryForObject("select count(distinct x.user_id) from (" + REACHED
                + " and g.id not in (:grants) and g.expires_at is null"
                + " and not (cast(:group as text) is not null and g.principal_type = 'GROUP'"
                + "          and g.principal_id = cast(:group as text)"
                + "          and (cast(:member as text) is null or m.user_id = cast(:member as text)))"
                + ") x join users u on u.id = x.user_id where x.role_id = :role and u.tenant_id = :tenant"
                + " and upper(coalesce(u.status, '')) = 'ACTIVE'", params, Integer.class);
        return count == null ? 0 : count;
    }

    List<PersonRow> people(String tenantId, Collection<String> userIds) {
        if (userIds.isEmpty()) return List.of();
        return jdbc.query("select u.id, u.full_name, u.email, u.account_type, u.status, u.last_login_at from users u where"
                + LIVE_USER + " and u.id in (:ids) order by lower(coalesce(u.full_name, u.email)), u.id",
                new MapSqlParameterSource("tenant", tenantId).addValue("ids", userIds), AccessReadStore::person);
    }

    /** {@code notSignedInSince}: ACTIVE accounts with a grant whose last sign-in, or creation if none, is older. */
    record MemberFilter(String query, String roleId, String scopeType, String scopeId, Boolean external,
                        OffsetDateTime notSignedInSince) {

        static final MemberFilter EVERYONE = new MemberFilter(null, null, null, null, null, null);

        /** The people the overview's DORMANT_WITH_ACCESS counts. */
        static MemberFilter dormantFor(int days) {
            return new MemberFilter(null, null, null, null, null, since(days));
        }

        static OffsetDateTime since(Integer days) {
            return days == null ? null : OffsetDateTime.now().minusDays(days);
        }
    }

    List<PersonRow> members(String tenantId, MemberFilter filter, Collection<String> internalTypes, int offset, int limit) {
        return jdbc.query("select u.id, u.full_name, u.email, u.account_type, u.status, u.last_login_at from users u where"
                        + memberWhere(filter) + " order by lower(coalesce(u.full_name, u.email)), u.id offset :offset limit :limit",
                memberParams(tenantId, filter, internalTypes).addValue("offset", offset).addValue("limit", limit),
                AccessReadStore::person);
    }

    long countMembers(String tenantId, MemberFilter filter, Collection<String> internalTypes) {
        Long count = jdbc.queryForObject("select count(*) from users u where" + memberWhere(filter),
                memberParams(tenantId, filter, internalTypes), Long.class);
        return count == null ? 0 : count;
    }

    private static String memberWhere(MemberFilter filter) {
        StringBuilder sql = new StringBuilder(LIVE_USER);
        if (filter.query() != null) {
            sql.append(" and (lower(coalesce(u.full_name, '')) like :query or lower(coalesce(u.email, '')) like :query)");
        }
        if (filter.external() != null) {
            sql.append(" and lower(trim(coalesce(u.account_type, ''))) ").append(filter.external() ? "not in" : "in")
                    .append(" (:internal)");
        }
        if (filter.roleId() != null || filter.scopeType() != null) {
            sql.append(" and u.id in (select x.user_id from (").append(REACHED).append(") x where true");
            if (filter.roleId() != null) sql.append(" and x.role_id = :role");
            if (filter.scopeType() != null) sql.append(" and x.scope_type = :scopeType");
            if (filter.scopeId() != null) sql.append(" and x.scope_id = :scopeId");
            sql.append(')');
        }
        if (filter.notSignedInSince() != null) {
            sql.append(" and upper(coalesce(u.status, '')) = 'ACTIVE' and coalesce(u.last_login_at, u.created_at) < :since"
                    + " and u.id in (select x.user_id from (").append(REACHED).append(") x where x.role_id <> :student)");
        }
        // Accounts the system keeps for itself are left out, unless one holds a role: then it must be seen.
        sql.append(" and (lower(trim(coalesce(u.account_type, ''))) not in ('seed', 'system') or u.id in (select x.user_id from (")
                .append(REACHED).append(") x))");
        // Students have their own screens; here they appear only when asked for by role. A student is an account of the
        // student kind, or one whose every role is Học sinh.
        if (filter.roleId() == null) {
            sql.append(" and (u.id in (select x.user_id from (").append(REACHED).append(") x where x.role_id <> :student)")
                    .append(" or (lower(coalesce(u.account_type, '')) not in ('lms', 'student') and u.id not in (select x.user_id from (")
                    .append(REACHED).append(") x where x.role_id = :student)))");
        }
        return sql.toString();
    }

    private static MapSqlParameterSource memberParams(String tenantId, MemberFilter filter, Collection<String> internal) {
        return now(tenantId).addValue("internal", internal).addValue("role", filter.roleId())
                .addValue("student", com.erg.ergspringboot.authorization.catalog.BusinessRoleCatalog.STUDENT)
                .addValue("since", filter.notSignedInSince()).addValue("scopeType", filter.scopeType()).addValue("scopeId", filter.scopeId())
                .addValue("query", filter.query() == null ? null : "%" + escape(filter.query()) + "%");
    }

    static String escape(String query) {
        return query.trim().toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String where(GrantFilter filter) {
        StringBuilder sql = new StringBuilder(" where true");
        if (filter.id() != null) sql.append(" and g.id = :id");
        if (filter.principalType() != null) sql.append(" and g.principal_type = :principalType");
        if (filter.principalIds() != null) sql.append(" and g.principal_id in (:principals)");
        if (filter.roleId() != null) sql.append(" and g.role_id = :role");
        if ("ACTIVE".equals(filter.status())) {
            sql.append(" and g.revoked_at is null and (g.expires_at is null or g.expires_at > :now)");
        } else if ("EXPIRED".equals(filter.status())) {
            sql.append(" and g.revoked_at is null and g.expires_at <= :now");
        } else if ("REVOKED".equals(filter.status())) {
            sql.append(" and g.revoked_at is not null");
        }
        if (filter.expiringWithinDays() != null) {
            sql.append(" and g.revoked_at is null and g.expires_at > :now and g.expires_at <= :until");
        }
        return sql.toString();
    }

    private static MapSqlParameterSource params(String tenantId, GrantFilter filter) {
        OffsetDateTime now = OffsetDateTime.now();
        return new MapSqlParameterSource("tenant", tenantId).addValue("now", now).addValue("id", filter.id())
                .addValue("principalType", filter.principalType())
                .addValue("principals", filter.principalIds() == null || filter.principalIds().isEmpty()
                        ? List.of("") : filter.principalIds())
                .addValue("role", filter.roleId())
                .addValue("until", filter.expiringWithinDays() == null ? now : now.plusDays(filter.expiringWithinDays()));
    }

    private static MapSqlParameterSource now(String tenantId) {
        return new MapSqlParameterSource("tenant", tenantId).addValue("now", OffsetDateTime.now());
    }

    private static GrantRow grant(ResultSet row, int index) throws SQLException {
        return new GrantRow(row.getString("id"), row.getString("principal_type"), row.getString("principal_id"),
                row.getString("principal_name"), row.getString("role_id"), row.getString("role_name"),
                row.getString("scope_type"), row.getString("scope_id"), row.getString("scope_label"),
                row.getObject("expires_at", OffsetDateTime.class), row.getString("granted_by"),
                row.getString("granted_by_name"), row.getObject("granted_at", OffsetDateTime.class),
                row.getObject("revoked_at", OffsetDateTime.class), row.getString("reason"));
    }

    private static PersonRow person(ResultSet row, int index) throws SQLException {
        return new PersonRow(row.getString("id"), row.getString("full_name"), row.getString("email"),
                row.getString("account_type"), row.getString("status"), row.getObject("last_login_at", OffsetDateTime.class));
    }
}
