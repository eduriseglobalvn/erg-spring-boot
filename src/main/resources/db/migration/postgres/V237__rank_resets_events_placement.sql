-- BUG-100: the admin sets the rank resets (a new season from 00:00 Vietnam time of starts_on, 5 placement games) and rank events
-- (XP x multiplier in [starts_at, ends_at); 1 is an announcement only). BUG-099 reads the placement progress per student.
create table student_rank_reset (
    tenant_id varchar(255) not null,
    starts_on date not null,
    name varchar(120),
    announcement text,
    created_by varchar(64),
    created_at timestamptz not null default now(),
    primary key (tenant_id, starts_on)
);

create table student_rank_event (
    tenant_id varchar(255) not null,
    id varchar(64) not null,
    title varchar(160) not null,
    note text,
    starts_at timestamptz not null,
    ends_at timestamptz not null,
    multiplier numeric(4, 2) not null default 1 check (multiplier >= 1 and multiplier <= 3),
    created_by varchar(64),
    created_at timestamptz not null default now(),
    check (ends_at > starts_at),
    primary key (tenant_id, id)
);

create index student_rank_reset_tenant on student_rank_reset (tenant_id, starts_on);
create index student_rank_event_tenant on student_rank_event (tenant_id, starts_at);

alter table student_rank
    add column placement_left smallint not null default 0,
    add column placement_wins smallint not null default 0;

-- The admin pauses rank or PET (e.g. during the semester exams): nothing is gained or lost in [starts_at, ends_at),
-- ends_at null = still paused. Turning it back on never back-charges the paused time.
create table engagement_pause (
    tenant_id varchar(255) not null,
    scope varchar(8) not null check (scope in ('RANK', 'PET')),
    starts_at timestamptz not null,
    ends_at timestamptz,
    created_by varchar(64),
    check (ends_at is null or ends_at > starts_at),
    primary key (tenant_id, scope, starts_at)
);
create unique index engagement_pause_open on engagement_pause (tenant_id, scope) where ends_at is null;

alter table student_rank_reset enable row level security;
create policy student_rank_reset_tenant_isolation on student_rank_reset
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
alter table student_rank_event enable row level security;
create policy student_rank_event_tenant_isolation on student_rank_event
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
alter table engagement_pause enable row level security;
create policy engagement_pause_tenant_isolation on engagement_pause
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
