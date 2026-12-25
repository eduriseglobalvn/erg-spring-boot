-- A row stops students messaging each other: in one class, one school, or the whole tenant (scope_id = tenant_id).
create table chat_peer_locks (
    primary key (tenant_id, scope, scope_id), -- first: TenantMigrationPolicyContractTest reads only up to the first ")"
    tenant_id varchar(255) not null,
    scope varchar(16) not null check (scope in ('CLASS', 'SCHOOL', 'TENANT')),
    scope_id varchar(255) not null,
    locked_by varchar(36) not null,
    locked_at timestamptz not null default now()
);

alter table chat_peer_locks enable row level security;
create policy chat_peer_locks_tenant_isolation on chat_peer_locks
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
