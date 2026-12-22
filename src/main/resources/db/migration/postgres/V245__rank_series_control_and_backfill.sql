-- #272: a teacher or admin cancels a student's promotion series or counts one win by hand (reason required, kept here), and the
-- admin's one-off make-up of the series stuck since 17/12/2026 (run by hand through the backfillRankSeries mutation, never on deploy).

create table student_rank_series_control (
    id varchar(36) primary key,
    tenant_id varchar(255) not null,
    student_id varchar(36) not null,
    class_id varchar(36) not null,
    season_key varchar(16) not null,
    action varchar(16) not null check (action in ('CANCEL', 'WIN')),
    reason varchar(500) not null,
    actor_id varchar(64) not null,
    state_before varchar(80) not null,
    state_after varchar(80) not null,
    created_at timestamptz not null default now()
);
create index student_rank_series_control_student on student_rank_series_control (tenant_id, student_id, created_at);

-- One row per student once the make-up was applied: a second run skips the student.
create table student_rank_series_backfill (
    tenant_id varchar(255) not null,
    student_id varchar(36) not null,
    season_key varchar(16) not null,
    name varchar(32) not null,
    applied_by varchar(64) not null,
    applied_at timestamptz not null default now(),
    credits integer not null,
    xp integer not null,
    state_before varchar(80) not null,
    state_after varchar(80) not null,
    primary key (tenant_id, student_id, season_key, name)
);

alter table student_rank_series_control enable row level security;
create policy student_rank_series_control_tenant_isolation on student_rank_series_control
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
alter table student_rank_series_backfill enable row level security;
create policy student_rank_series_backfill_tenant_isolation on student_rank_series_backfill
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

create index student_rank_series_backfill_tenant on student_rank_series_backfill (tenant_id, season_key, student_id);
