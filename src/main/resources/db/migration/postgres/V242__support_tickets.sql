-- "Hỏi hệ thống": a teacher asks how something works, reports wrong XP or a bug; the system staff answer and close it.
create table support_ticket (
    tenant_id varchar(255) not null,
    id varchar(64) not null,
    created_by varchar(64) not null,
    kind varchar(8) not null check (kind in ('HOW_TO', 'XP', 'BUG')),
    body text not null,
    class_id varchar(36),
    student_id varchar(36),
    assignment_id varchar(36),
    status varchar(8) not null default 'OPEN' check (status in ('OPEN', 'DONE')),
    handled_by varchar(64),
    handled_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    primary key (tenant_id, id)
);
create index support_ticket_list on support_ticket (tenant_id, updated_at desc);
create index support_ticket_author on support_ticket (tenant_id, created_by, updated_at desc);

create table support_ticket_reply (
    tenant_id varchar(255) not null,
    id varchar(64) not null,
    ticket_id varchar(64) not null,
    sender_id varchar(64) not null,
    body text not null,
    created_at timestamptz not null default now(),
    primary key (tenant_id, id),
    foreign key (tenant_id, ticket_id) references support_ticket (tenant_id, id) on delete cascade
);
create index support_ticket_reply_ticket on support_ticket_reply (tenant_id, ticket_id, created_at);

alter table support_ticket enable row level security;
create policy support_ticket_tenant_isolation on support_ticket
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
alter table support_ticket_reply enable row level security;
create policy support_ticket_reply_tenant_isolation on support_ticket_reply
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
