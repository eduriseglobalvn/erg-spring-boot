package com.erg.ergspringboot.calendar.internal.schedule;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.calendar.TeacherPeriod;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** One query for the period sheets: events of a status joined to their teachers and display names. */
@Component
class TeachingPeriodReadAdapter implements TeachingPeriodReadPort {

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    /** The columns {@link #teachingPeriod} reads, besides {@code session_slots}. */
    private static final String EVENT_COLUMNS = """
            e.id, t.teacher_user_id, coalesce(u.full_name, t.display_name_snapshot, '') teacher_name, t.role,
            e.academic_class_id, coalesce(c.name, '') class_name, e.subject_id, coalesce(s.name, '') subject_name,
            e.school_id, coalesce(sc.name, '') school_name, e.level_id, coalesce(l.name, '') level_name,
            e.start_at, e.end_at, e.period_start, e.period_count, c.grade class_grade
            """;

    /**
     * The period numbers of row {@code e}'s session in its timetable template: the batch's, else the school's on the
     * event date, else the tenant default (as {@link PeriodTemplateService#templateForSchool}). A row with no known
     * session (bulk import stores any text) takes the session of the template slot of its first period.
     */
    private static final String SESSION_SLOTS = """
            array(
                select ts.period_no::int from (select coalesce(
                    (select b.period_template_id from teaching_schedule_batches b
                     where b.id = e.batch_id and b.tenant_id = e.tenant_id),
                    (select sp.template_id from school_period_templates sp
                     join teaching_period_templates own_tpl on own_tpl.id = sp.template_id and own_tpl.tenant_id = e.tenant_id
                     where sp.school_id = e.school_id and sp.tenant_id = e.tenant_id
                       and sp.effective_from <= (e.start_at at time zone 'Asia/Ho_Chi_Minh')::date
                     order by sp.effective_from desc limit 1),
                    (select d.id from teaching_period_templates d where d.tenant_id = e.tenant_id and d.is_default)) id) tpl
                join teaching_period_template_slots ts on ts.template_id = tpl.id
                where ts.session = case when e.session in ('MORNING', 'AFTERNOON', 'EVENING') then e.session else (
                    select own.session from teaching_period_template_slots own
                    where own.template_id = tpl.id and own.period_no = e.period_start) end
                order by ts.period_no) session_slots
            """;

    /** Teacher {@code t} is VISITING on a profile of the event's tenant; no profile means REGULAR. */
    private static final String VISITING_TEACHER = """
             and exists (select 1 from employee_profiles ep where ep.tenant_id = e.tenant_id
                 and ep.user_id = t.teacher_user_id and ep.teacher_type = 'VISITING') = :visiting
            """;

    private final NamedParameterJdbcTemplate jdbc;

    TeachingPeriodReadAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TeachingPeriod> periods(String tenantId, LocalDate from, LocalDate to, String status, String schoolId,
            String teacherUserId, String teacherType) {
        if (!PUBLISHED.equals(status) && !CANCELLED.equals(status)) {
            throw new IllegalArgumentException("status must be PUBLISHED or CANCELLED");
        }
        // CANCELLED: only lessons that fell through for the teacher; superseded rows (REPLACED, DRAFT_REMOVED) and
        // pre-V158 rows with no reason were never a lesson the teacher should see as cancelled.
        String onlyReal = CANCELLED.equals(status)
                ? " and e.cancel_reason in ('HOLIDAY', 'ADMIN_CANCEL', 'BATCH_CANCELLED')"
                : "";
        String narrowed = narrowed(schoolId, teacherUserId, teacherType);
        return jdbc.query("select " + EVENT_COLUMNS + ", " + SESSION_SLOTS + """
                from teaching_schedule_events e
                join teaching_schedule_event_teachers t on t.event_id = e.id and t.tenant_id = e.tenant_id
                left join users u on u.id = t.teacher_user_id
                left join academic_classes c on c.id = e.academic_class_id
                left join curriculum_subjects s on s.id = e.subject_id
                left join education_units sc on sc.id = e.school_id
                left join curriculum_levels l on l.id = e.level_id
                where e.tenant_id = :tenant and e.status = :status and e.start_at >= :from and e.start_at < :to
                """ + onlyReal + narrowed + " " + """
                order by e.start_at, c.name, t.teacher_user_id
                """, new MapSqlParameterSource("tenant", tenantId).addValue("status", status)
                        .addValue("school", schoolId).addValue("teacher", teacherUserId)
                        .addValue("visiting", "VISITING".equals(teacherType))
                        .addValue("from", Timestamp.from(from.atStartOfDay(VIETNAM).toInstant()))
                        .addValue("to", Timestamp.from(to.plusDays(1).atStartOfDay(VIETNAM).toInstant())),
                (rs, i) -> teachingPeriod(rs));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> teacherIds(String tenantId, LocalDate from, LocalDate to) {
        return new HashSet<>(jdbc.queryForList("""
                select distinct t.teacher_user_id
                from teaching_schedule_events e
                join teaching_schedule_event_teachers t on t.event_id = e.id and t.tenant_id = e.tenant_id
                where e.tenant_id = :tenant and e.status = 'PUBLISHED' and e.start_at >= :from and e.start_at < :to
                """, new MapSqlParameterSource("tenant", tenantId)
                        .addValue("from", Timestamp.from(from.atStartOfDay(VIETNAM).toInstant()))
                        .addValue("to", Timestamp.from(to.plusDays(1).atStartOfDay(VIETNAM).toInstant())), String.class));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, List<TeacherPeriod>> teacherPeriods(String tenantId, Collection<String> teacherUserIds,
            LocalDate from, LocalDate to) {
        Map<String, List<TeacherPeriod>> result = new LinkedHashMap<>();
        if (teacherUserIds.isEmpty()) return result;
        // same overlap rule as CalendarReadPort.teacherPeriods: the event touches [from 00:00, to + 1 day 00:00) Vietnam time
        jdbc.query("""
                select t.teacher_user_id, t.role, e.id, e.start_at, e.end_at, c.name class_name, s.name subject_name,
                       e.room_name, e.academic_class_id, e.subject_id, e.school_id, e.level_id, e.period_start, e.period_count
                from teaching_schedule_events e
                join teaching_schedule_event_teachers t on t.event_id = e.id and t.tenant_id = e.tenant_id
                left join academic_classes c on c.id = e.academic_class_id
                left join curriculum_subjects s on s.id = e.subject_id
                where e.tenant_id = :tenant and e.status = 'PUBLISHED' and t.teacher_user_id in (:teachers)
                  and e.start_at < :to and e.end_at > :from
                order by e.start_at, e.id
                """, new MapSqlParameterSource("tenant", tenantId).addValue("teachers", teacherUserIds)
                        .addValue("from", Timestamp.from(from.atStartOfDay(VIETNAM).toInstant()))
                        .addValue("to", Timestamp.from(to.plusDays(1).atStartOfDay(VIETNAM).toInstant())),
                rs -> {
                    result.computeIfAbsent(rs.getString("teacher_user_id"), k -> new java.util.ArrayList<>())
                            .add(new TeacherPeriod(rs.getTimestamp("start_at").toInstant(),
                                    rs.getTimestamp("end_at").toInstant(), rs.getString("class_name"),
                                    rs.getString("subject_name"), rs.getString("room_name"), rs.getString("id"),
                                    rs.getString("academic_class_id"), rs.getString("subject_id"),
                                    rs.getString("school_id"), rs.getString("level_id"), rs.getInt("period_start"),
                                    rs.getInt("period_count"), rs.getString("role")));
                });
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public PeriodSlice periodSlice(String tenantId, LocalDate from, LocalDate to, Instant before, String role, String schoolId,
            String teacherUserId, String teacherType, int offset, int limit) {
        String narrowed = narrowed(schoolId, teacherUserId, teacherType);
        MapSqlParameterSource params = new MapSqlParameterSource("tenant", tenantId).addValue("role", role)
                .addValue("school", schoolId).addValue("teacher", teacherUserId)
                .addValue("visiting", "VISITING".equals(teacherType))
                .addValue("from", Timestamp.from(from.atStartOfDay(VIETNAM).toInstant()))
                .addValue("to", Timestamp.from(to.plusDays(1).atStartOfDay(VIETNAM).toInstant()))
                .addValue("before", before == null ? null : Timestamp.from(before)).addValue("offset", offset).addValue("limit", limit);
        // generate_series spreads an event over its periods like TeachingSheets.expand; "C" collation = Java String order
        String periods = "with p as (select " + EVENT_COLUMNS + """
                           , e.tenant_id, e.batch_id, e.session,
                           greatest(1, e.period_count) n,
                           floor(extract(epoch from (e.end_at - e.start_at)) * 1000)::bigint / greatest(1, e.period_count) each_ms
                    from teaching_schedule_events e
                    join teaching_schedule_event_teachers t on t.event_id = e.id and t.tenant_id = e.tenant_id
                    left join users u on u.id = t.teacher_user_id
                    left join academic_classes c on c.id = e.academic_class_id
                    left join curriculum_subjects s on s.id = e.subject_id
                    left join education_units sc on sc.id = e.school_id
                    left join curriculum_levels l on l.id = e.level_id
                    where e.tenant_id = :tenant and e.status = 'PUBLISHED' and t.role = :role
                      and e.start_at >= :from and e.start_at < :to
                """ + narrowed + """
                ), x0 as (
                    select p.*, k, p.start_at + (p.each_ms * k)::double precision * interval '1 millisecond' tiet_from
                    from p cross join lateral generate_series(0, p.n - 1) k
                ), x as (
                    select * from x0 where cast(:before as timestamptz) is null or tiet_from < cast(:before as timestamptz)
                )
                """;
        int[] total = {-1};
        String order = """
                order by tiet_from, school_name collate "C", class_name collate "C", period_start + k, id, teacher_user_id
                """;
        List<PeriodRow> rows = jdbc.query(periods + "select e.*, " + SESSION_SLOTS
                + " from (select x.*, count(*) over () total from x " + order + " offset :offset limit :limit) e " + order,
                params, (rs, i) -> {
                    Instant start = rs.getTimestamp("tiet_from").toInstant();
                    TeachingPeriod event = teachingPeriod(rs);
                    total[0] = rs.getInt("total");
                    return new PeriodRow(event, rs.getInt("period_start") + rs.getInt("k"), start,
                            start.plusMillis(rs.getLong("each_ms")));
                });
        if (total[0] < 0) total[0] = offset == 0 ? 0 : totalOf(periods, params); // a page past the end still reports the total
        return new PeriodSlice(rows, total[0]);
    }

    private static String narrowed(String schoolId, String teacherUserId, String teacherType) {
        return (schoolId == null ? "" : " and e.school_id = :school")
                + (teacherUserId == null ? "" : " and t.teacher_user_id = :teacher")
                + (teacherType == null ? "" : VISITING_TEACHER);
    }

    private static TeachingPeriod teachingPeriod(ResultSet rs) throws SQLException {
        return new TeachingPeriod(rs.getString("id"), rs.getString("teacher_user_id"), rs.getString("teacher_name"),
                rs.getString("role"), rs.getString("academic_class_id"), rs.getString("class_name"),
                rs.getString("subject_id"), rs.getString("subject_name"), rs.getString("school_id"),
                rs.getString("school_name"), rs.getString("level_id"), rs.getString("level_name"),
                rs.getTimestamp("start_at").toInstant(), rs.getTimestamp("end_at").toInstant(), rs.getInt("period_start"),
                rs.getInt("period_count"), rs.getString("class_grade"),
                List.of((Integer[]) rs.getArray("session_slots").getArray()));
    }

    private int totalOf(String periods, MapSqlParameterSource params) {
        Integer total = jdbc.queryForObject(periods + "select count(*) from x", params, Integer.class);
        return total == null ? 0 : total;
    }
}
