package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.internal.access.AccessViews.ScopeOption;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The places a grant can be put on: centres and schools of {@code education_units}, and classes. */
@Service
public class AccessScopes {

    static final String TENANT = "TENANT";
    static final String CENTER = "CENTER";
    static final String SCHOOL = "SCHOOL";
    static final String CLASS = "CLASS";
    static final List<String> TYPES = List.of(TENANT, CENTER, SCHOOL, CLASS);
    static final String TENANT_LABEL = "Toàn tổ chức";
    private static final int MAX = 50;

    /** Same reading of the free-text unit type as the session scope: a school word, else a system word, else a centre. */
    private static final String UNIT_TYPE = "case when lower(coalesce(e.type, '')) ~ 'school|campus|primary|secondary|high|k12|kindergarten'"
            + " then 'SCHOOL' when lower(coalesce(e.type, '')) like '%system%' then 'SYSTEM' else 'CENTER' end";

    private static final String LIVE = " upper(coalesce(e.status, 'ACTIVE')) not in ('DELETED', 'ARCHIVED')";

    private final NamedParameterJdbcTemplate jdbc;

    AccessScopes(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<ScopeOption> search(String tenantId, String type, String query, String parentId) {
        String wanted = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!TYPES.contains(wanted) || TENANT.equals(wanted)) {
            throw new AccessException(AccessException.Code.SCOPE_TYPE_INVALID);
        }
        String like = query == null || query.isBlank() ? null : "%" + AccessReadStore.escape(query) + "%";
        String parent = parentId == null || parentId.isBlank() ? null : parentId.trim();
        MapSqlParameterSource params = new MapSqlParameterSource("tenant", tenantId).addValue("type", wanted)
                .addValue("query", like).addValue("parent", parent).addValue("max", MAX);
        String sql = CLASS.equals(wanted)
                ? "select c.id, c.name as label, e.name as parent from academic_classes c"
                        + " left join education_units e on e.id = c.school_id and e.tenant_id = :tenant"
                        + " where c.tenant_id = :tenant and upper(coalesce(c.status, 'ACTIVE')) not in ('DELETED', 'ARCHIVED')"
                        + " and (cast(:parent as text) is null or c.school_id = :parent)"
                        + " and (cast(:query as text) is null or lower(c.name) like :query)"
                        + " order by lower(c.name), e.name, c.id limit :max"
                : "select e.id, e.name as label, p.name as parent from education_units e"
                        + " left join education_units p on p.id = e.parent_id and p.tenant_id = :tenant"
                        + " where e.tenant_id = :tenant and" + LIVE + " and " + UNIT_TYPE + " = :type"
                        + " and (cast(:parent as text) is null or e.parent_id = :parent)"
                        + " and (cast(:query as text) is null or lower(e.name) like :query)"
                        + " order by lower(e.name), e.id limit :max";
        return jdbc.query(sql, params, (row, index) -> new ScopeOption(row.getString("id"), wanted,
                row.getString("label"), row.getString("parent")));
    }

    @Transactional(readOnly = true)
    public boolean exists(String tenantId, String type, String id) {
        if (id == null || id.isBlank()) return false;
        MapSqlParameterSource params = new MapSqlParameterSource("tenant", tenantId).addValue("id", id).addValue("type", type);
        String sql = CLASS.equals(type)
                ? "select count(*) from academic_classes c where c.tenant_id = :tenant and c.id = :id"
                        + " and upper(coalesce(c.status, 'ACTIVE')) not in ('DELETED', 'ARCHIVED')"
                : "select count(*) from education_units e where e.tenant_id = :tenant and e.id = :id and" + LIVE
                        + " and " + UNIT_TYPE + " = :type";
        Integer count = jdbc.queryForObject(sql, params, Integer.class);
        return count != null && count > 0;
    }

    @Transactional(readOnly = true)
    public List<String> below(String tenantId, Collection<String> unitIds) {
        return jdbc.queryForList("with recursive down(id) as (select e.id from education_units e where e.tenant_id = :tenant"
                        + " and e.parent_id in (:ids) union select e.id from education_units e join down on e.parent_id = down.id"
                        + " where e.tenant_id = :tenant) select id from down",
                new MapSqlParameterSource("tenant", tenantId).addValue("ids", unitIds), String.class);
    }

    /** The unit (or the class's school) and every unit above it; {@code union} stops a loop in the data. */
    @Transactional(readOnly = true)
    public List<String> selfAndAncestors(String tenantId, String type, String id) {
        if (id == null) return List.of();
        String start = CLASS.equals(type)
                ? "select c.school_id from academic_classes c where c.tenant_id = :tenant and c.id = :id" : "select cast(:id as text)";
        return jdbc.queryForList("with recursive up(id) as (" + start + " union select cast(e.parent_id as text) from education_units e"
                        + " join up on e.id = up.id where e.tenant_id = :tenant and e.parent_id is not null) select id from up",
                new MapSqlParameterSource("tenant", tenantId).addValue("id", id), String.class);
    }
}
