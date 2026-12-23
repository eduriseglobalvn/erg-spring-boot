-- #254: the admin and teacher home page charts read these small rollups, never lms_attempts.
-- HomeActivityRollup adds each hand-in a few seconds after it commits; erg_rebuild_lms_activity recomputes a day range
-- from the attempts (the 90-day backfill below, then nightly for the last week to heal anything the increments missed).
-- A day is a Vietnam calendar day. Only assigned work counts (self-practice has no assignment); test students never count.

create table lms_activity_daily (
    primary key (tenant_id, day, class_id, kind), -- first: TenantMigrationPolicyContractTest reads only up to the first ")"
    tenant_id varchar(255) not null,
    day date not null,
    class_id varchar(255) not null,
    kind varchar(16) not null,
    school_id varchar(255) not null,
    submissions integer not null default 0,
    score_sum double precision not null default 0, -- sum of percent (0-100) of the hand-ins whose score is final
    scored_count integer not null default 0
);

-- Kept for today and the 8 days before it (today against the same hour of the last 7 days).
create table lms_activity_hourly (
    primary key (tenant_id, day, class_id, hour), -- first: see lms_activity_daily
    tenant_id varchar(255) not null,
    day date not null,
    class_id varchar(255) not null,
    hour smallint not null,
    school_id varchar(255) not null,
    submissions integer not null default 0
);

-- One row per student and day, at the class of the day's first hand-in: "active students" is a row count. Kept 15 days.
create table lms_activity_student_days (
    primary key (tenant_id, day, student_id), -- first: see lms_activity_daily
    tenant_id varchar(255) not null,
    day date not null,
    student_id varchar(255) not null,
    class_id varchar(255) not null,
    school_id varchar(255) not null
);

alter table lms_activity_daily enable row level security;
create policy lms_activity_daily_tenant_isolation on lms_activity_daily
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table lms_activity_hourly enable row level security;
create policy lms_activity_hourly_tenant_isolation on lms_activity_hourly
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table lms_activity_student_days enable row level security;
create policy lms_activity_student_days_tenant_isolation on lms_activity_student_days
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- The one definition of "a hand-in that counts", shared by the increments and the rebuild.
-- security_invoker: the caller's row level security applies, not the view owner's.
create view lms_activity_facts with (security_invoker = true) as
select a.tenant_id,
       a.id as attempt_id,
       a.student_id,
       c.school_id,
       c.id as class_id,
       (a.submitted_at at time zone 'Asia/Ho_Chi_Minh')::date as day,
       extract(hour from a.submitted_at at time zone 'Asia/Ho_Chi_Minh')::smallint as hour,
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
where a.submitted_at is not null
  and a.student_id is not null
  and lower(coalesce(a.status, '')) in ('submitted', 'needs_review', 'review_required', 'graded', 'completed')
  and p.student_ref is null;

-- Recomputes the three rollups for the Vietnam days p_from..p_to, then drops hourly and student rows past their keep time.
create function erg_rebuild_lms_activity(p_from date, p_to date) returns void language sql as $$
    delete from lms_activity_daily where day between p_from and p_to;
    insert into lms_activity_daily (tenant_id, day, class_id, kind, school_id, submissions, score_sum, scored_count)
    select tenant_id, day, class_id, kind, min(school_id), count(*),
           coalesce(sum(percent) filter (where scored), 0), count(*) filter (where scored)
    from lms_activity_facts
    where submitted_at >= (p_from::timestamp at time zone 'Asia/Ho_Chi_Minh')
      and submitted_at < ((p_to + 1)::timestamp at time zone 'Asia/Ho_Chi_Minh')
    group by tenant_id, day, class_id, kind;

    delete from lms_activity_hourly where day between p_from and p_to;
    insert into lms_activity_hourly (tenant_id, day, class_id, hour, school_id, submissions)
    select tenant_id, day, class_id, hour, min(school_id), count(*)
    from lms_activity_facts
    where submitted_at >= (greatest(p_from, (now() at time zone 'Asia/Ho_Chi_Minh')::date - 8)::timestamp at time zone 'Asia/Ho_Chi_Minh')
      and submitted_at < ((p_to + 1)::timestamp at time zone 'Asia/Ho_Chi_Minh')
    group by tenant_id, day, class_id, hour;

    delete from lms_activity_student_days where day between p_from and p_to;
    insert into lms_activity_student_days (tenant_id, day, student_id, class_id, school_id)
    select distinct on (tenant_id, day, student_id) tenant_id, day, student_id, class_id, school_id
    from lms_activity_facts
    where submitted_at >= (greatest(p_from, (now() at time zone 'Asia/Ho_Chi_Minh')::date - 14)::timestamp at time zone 'Asia/Ho_Chi_Minh')
      and submitted_at < ((p_to + 1)::timestamp at time zone 'Asia/Ho_Chi_Minh')
    order by tenant_id, day, student_id, submitted_at;

    delete from lms_activity_hourly where day < (now() at time zone 'Asia/Ho_Chi_Minh')::date - 8;
    delete from lms_activity_student_days where day < (now() at time zone 'Asia/Ho_Chi_Minh')::date - 14;
$$;

-- The source tables are FORCE RLS; the backfill acts on all tenants (transaction-local).
select set_config('app.maintenance_mode', 'true', true);
select erg_rebuild_lms_activity((now() at time zone 'Asia/Ho_Chi_Minh')::date - 89, (now() at time zone 'Asia/Ho_Chi_Minh')::date);
