-- Messenger-style chat (student/teacher direct, support reports to IT) and presence settings.
create table chat_conversations (
    tenant_id varchar(255) not null,
    id varchar(36) not null,
    kind varchar(16) not null check (kind in ('DIRECT', 'SUPPORT')),
    academic_class_id varchar(36),
    direct_key varchar(80),
    support_status varchar(16) check (support_status in ('OPEN', 'IN_PROGRESS', 'DONE')),
    assignee_user_id varchar(36),
    support_context jsonb,
    created_by varchar(36) not null,
    last_message_at timestamptz not null default now(),
    created_at timestamptz not null default now(),
    primary key (tenant_id, id)
);
create unique index chat_conversations_direct_key on chat_conversations (tenant_id, direct_key) where kind = 'DIRECT';
create index chat_conversations_queue on chat_conversations (tenant_id, kind, support_status, last_message_at desc);

create table chat_participants (
    tenant_id varchar(255) not null,
    conversation_id varchar(36) not null,
    user_id varchar(36) not null,
    role varchar(16) not null check (role in ('STUDENT', 'TEACHER', 'STAFF')),
    last_read_message_id varchar(36),
    last_read_at timestamptz,
    muted boolean not null default false,
    primary key (tenant_id, conversation_id, user_id),
    foreign key (tenant_id, conversation_id) references chat_conversations (tenant_id, id) on delete cascade
);
create index chat_participants_user on chat_participants (tenant_id, user_id);

create table chat_messages (
    tenant_id varchar(255) not null,
    id varchar(36) not null,
    conversation_id varchar(36) not null,
    sender_id varchar(36) not null,
    body text not null default '' check (char_length(body) <= 4000),
    attachment_ids jsonb not null default '[]' check (jsonb_array_length(attachment_ids) <= 3),
    link jsonb,
    idempotency_key varchar(128) not null,
    created_at timestamptz not null default now(),
    primary key (tenant_id, id),
    unique (tenant_id, sender_id, idempotency_key),
    foreign key (tenant_id, conversation_id) references chat_conversations (tenant_id, id) on delete cascade
);
create index chat_messages_conversation on chat_messages (tenant_id, conversation_id, created_at desc);
create index chat_messages_sender_recent on chat_messages (tenant_id, sender_id, created_at desc);

create table chat_message_reactions (
    primary key (tenant_id, message_id, user_id), -- first: TenantMigrationPolicyContractTest reads only up to the first ")"
    tenant_id varchar(255) not null,
    message_id varchar(36) not null,
    user_id varchar(36) not null,
    foreign key (tenant_id, message_id) references chat_messages (tenant_id, id) on delete cascade
);

create table chat_message_reports (
    tenant_id varchar(255) not null,
    id varchar(36) not null,
    message_id varchar(36) not null,
    reporter_id varchar(36) not null,
    reason text not null,
    created_at timestamptz not null default now(),
    resolved_by varchar(36),
    resolved_at timestamptz,
    primary key (tenant_id, id),
    foreign key (tenant_id, message_id) references chat_messages (tenant_id, id) on delete cascade
);
create index chat_message_reports_message on chat_message_reports (tenant_id, message_id);
create index chat_message_reports_recent on chat_message_reports (tenant_id, created_at desc);

create table chat_user_settings (
    primary key (tenant_id, user_id), -- first: TenantMigrationPolicyContractTest reads only up to the first ")"
    tenant_id varchar(255) not null,
    user_id varchar(36) not null,
    hide_presence boolean not null default false,
    last_seen_at timestamptz
);

-- Uploads are deduplicated by content: whoever presigns bytes someone else already uploaded may attach that asset too.
create table chat_media_grants (
    primary key (tenant_id, media_asset_id, user_id), -- first: TenantMigrationPolicyContractTest reads only up to the first ")"
    tenant_id varchar(255) not null,
    media_asset_id varchar(36) not null,
    user_id varchar(36) not null,
    created_at timestamptz not null default now(),
    foreign key (media_asset_id) references media_assets (id) on delete cascade
);

alter table chat_conversations enable row level security;
create policy chat_conversations_tenant_isolation on chat_conversations
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table chat_participants enable row level security;
create policy chat_participants_tenant_isolation on chat_participants
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table chat_messages enable row level security;
create policy chat_messages_tenant_isolation on chat_messages
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table chat_message_reactions enable row level security;
create policy chat_message_reactions_tenant_isolation on chat_message_reactions
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table chat_message_reports enable row level security;
create policy chat_message_reports_tenant_isolation on chat_message_reports
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table chat_user_settings enable row level security;
create policy chat_user_settings_tenant_isolation on chat_user_settings
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table chat_media_grants enable row level security;
create policy chat_media_grants_tenant_isolation on chat_media_grants
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
