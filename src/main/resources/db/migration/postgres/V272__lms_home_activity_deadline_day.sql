-- The home page charts counted an unfinished attempt when the sweep collected it. Homework is due at 23:59:59, so every
-- collected attempt landed on 0h of the next day. It now counts at the deadline it missed; a student's own hand-in
-- keeps its real time, late or not. The student rows also carry the hour of the first hand-in, so "active today" can
-- be compared with the same time last week.

alter table lms_activity_student_days add column first_hour smallint;

-- Same columns as V250; only day and hour change. A student's submit stores its retry key, the sweep has none.
-- The deadline is the one AttemptDeadlinePolicy enforces: the later of the frozen and the live one.
create or replace view lms_activity_facts with (security_invoker = true) as
select a.tenant_id,
       a.id as attempt_id,
       a.student_id,
       c.school_id,
       c.id as class_id,
       (t.counted_at at time zone 'Asia/Ho_Chi_Minh')::date as day,
       extract(hour from t.counted_at at time zone 'Asia/Ho_Chi_Minh')::smallint as hour,
       s.kind,
       (lower(a.status) not in ('needs_review', 'review_required') and a.percent is not null) as scored,
       a.percent,
       a.submitted_at
from lms_attempts a
join lms_assignments s on s.tenant_id = a.tenant_id and s.id = a.assignment_id
join academic_classes c on c.tenant_id = a.tenant_id and c.id = coalesce(nullif(a.class_id, ''), s.academic_class_id)
left join (select tenant_id, id as student_ref from lms_students where preview
           union
           select tenant_id, auth_user_id from lms_students where preview and auth_user_id is not null) p
       on p.tenant_id = a.tenant_id and p.student_ref = a.student_id
cross join lateral (
    select case
        when nullif(a.submit_idempotency_key, '') is null
             and (a.late or a.policy_snapshot ->> 'endedByTeacher' = 'true')
        -- least and greatest skip nulls: without any deadline the hand-in time stays.
        then least(a.submitted_at, greatest(
            case when pg_input_is_valid(a.policy_snapshot ->> 'deadlineAt', 'timestamptz')
                 then (a.policy_snapshot ->> 'deadlineAt')::timestamptz end,
            least(s.due_at, case when s.max_duration_minutes > 0
                                 then a.started_at + make_interval(mins => s.max_duration_minutes) end)))
        else a.submitted_at
    end as counted_at
) t
where a.submitted_at is not null
  and a.student_id is not null
  and lower(coalesce(a.status, '')) in ('submitted', 'needs_review', 'review_required', 'graded', 'completed')
  and p.student_ref is null;

-- As V250, but the range is on the counted day. An attempt is never counted after it was submitted, so submitted_at
-- still gives the lower bound; there is no upper one because the sweep may collect after p_to.
create or replace function erg_rebuild_lms_activity(p_from date, p_to date) returns void language sql as $$
    delete from lms_activity_daily where day between p_from and p_to;
    insert into lms_activity_daily (tenant_id, day, class_id, kind, school_id, submissions, score_sum, scored_count)
    select tenant_id, day, class_id, kind, min(school_id), count(*),
           coalesce(sum(percent) filter (where scored), 0), count(*) filter (where scored)
    from lms_activity_facts
    where submitted_at >= (p_from::timestamp at time zone 'Asia/Ho_Chi_Minh')
      and day between p_from and p_to
    group by tenant_id, day, class_id, kind;

    delete from lms_activity_hourly where day between p_from and p_to;
    insert into lms_activity_hourly (tenant_id, day, class_id, hour, school_id, submissions)
    select tenant_id, day, class_id, hour, min(school_id), count(*)
    from lms_activity_facts
    where submitted_at >= (greatest(p_from, (now() at time zone 'Asia/Ho_Chi_Minh')::date - 8)::timestamp at time zone 'Asia/Ho_Chi_Minh')
      and day between greatest(p_from, (now() at time zone 'Asia/Ho_Chi_Minh')::date - 8) and p_to
    group by tenant_id, day, class_id, hour;

    delete from lms_activity_student_days where day between p_from and p_to;
    insert into lms_activity_student_days (tenant_id, day, student_id, class_id, school_id, first_hour)
    select distinct on (tenant_id, day, student_id) tenant_id, day, student_id, class_id, school_id, hour
    from lms_activity_facts
    where submitted_at >= (greatest(p_from, (now() at time zone 'Asia/Ho_Chi_Minh')::date - 14)::timestamp at time zone 'Asia/Ho_Chi_Minh')
      and day between greatest(p_from, (now() at time zone 'Asia/Ho_Chi_Minh')::date - 14) and p_to
    order by tenant_id, day, student_id, hour, submitted_at;

    delete from lms_activity_hourly where day < (now() at time zone 'Asia/Ho_Chi_Minh')::date - 8;
    delete from lms_activity_student_days where day < (now() at time zone 'Asia/Ho_Chi_Minh')::date - 14;
$$;

-- The source tables are FORCE RLS; the recount acts on all tenants (transaction-local).
select set_config('app.maintenance_mode', 'true', true);
select erg_rebuild_lms_activity((now() at time zone 'Asia/Ho_Chi_Minh')::date - 89, (now() at time zone 'Asia/Ho_Chi_Minh')::date);
