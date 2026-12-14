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

alter table student_rank
    add column placement_left smallint not null default 0,
    add column placement_wins smallint not null default 0;
