-- What was done about a reported message: nothing wrong (DISMISS), a reminder, or a chat lock of one student.
-- A LOCK without locked_until lasts until someone lifts it.
create table chat_sanctions (
    primary key (tenant_id, id), -- first: TenantMigrationPolicyContractTest reads only up to the first ")"
    tenant_id varchar(255) not null,
    id varchar(36) not null,
    user_id varchar(36) not null,
    report_id varchar(36),
    message_id varchar(36),
    kind varchar(16) not null check (kind in ('DISMISS', 'REMIND', 'LOCK')),
    days int check (days in (1, 3, 7)),
    locked_until timestamptz,
    reason text not null default '',
    note varchar(500) not null default '',
    created_by varchar(36) not null,
    created_at timestamptz not null default now(),
    lifted_by varchar(36),
    lifted_at timestamptz,
    check ((days is null) = (locked_until is null)),
    check (kind = 'LOCK' or days is null)
);
create index chat_sanctions_user on chat_sanctions (tenant_id, user_id, created_at);
create index chat_sanctions_recent on chat_sanctions (tenant_id, created_at desc);

alter table chat_messages add column hidden_at timestamptz;

create table chat_banned_words (
    primary key (tenant_id, word), -- first: TenantMigrationPolicyContractTest reads only up to the first ")"
    tenant_id varchar(255) not null,
    word varchar(60) not null,
    created_by varchar(36),
    created_at timestamptz not null default now()
);

-- No row: BLOCK.
create table chat_word_settings (
    primary key (tenant_id), -- first: TenantMigrationPolicyContractTest reads only up to the first ")"
    tenant_id varchar(255) not null,
    mode varchar(8) not null check (mode in ('BLOCK', 'MASK'))
);

-- A first list for the schools already here; admins edit it on «Quản lý chat». Words that also mean something harmless
-- without their accents ("lon", "cac", "dm") are left out on purpose.
insert into chat_banned_words (tenant_id, word)
select t.tenant_id, w.word
from (select distinct tenant_id from education_units where tenant_id is not null) t
cross join unnest(array['địt', 'địt mẹ', 'đụ', 'lồn', 'cặc', 'cặk', 'buồi', 'đéo', 'đĩ', 'đjt', 'djt', 'đm', 'đmm',
    'đcm', 'dcm', 'đkm', 'dkm', 'vcl', 'vkl', 'vcc', 'cmm', 'clm', 'clgt', 'ngu như chó', 'fuck', 'bitch']) w(word);

alter table chat_sanctions enable row level security;
create policy chat_sanctions_tenant_isolation on chat_sanctions
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table chat_banned_words enable row level security;
create policy chat_banned_words_tenant_isolation on chat_banned_words
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

alter table chat_word_settings enable row level security;
create policy chat_word_settings_tenant_isolation on chat_word_settings
    using ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    with check ((select current_setting('app.maintenance_mode', true)) = 'true'
           or tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
