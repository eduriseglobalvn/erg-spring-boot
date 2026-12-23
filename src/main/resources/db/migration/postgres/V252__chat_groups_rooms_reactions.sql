-- Group chats (GROUP), one room per class (ROOM), and emoji reactions instead of a heart only.
alter table chat_conversations drop constraint chat_conversations_kind_check;
alter table chat_conversations add constraint chat_conversations_kind_check
    check (kind in ('DIRECT', 'SUPPORT', 'GROUP', 'ROOM'));
alter table chat_conversations add column title varchar(80);
create unique index chat_conversations_room on chat_conversations (tenant_id, academic_class_id) where kind = 'ROOM';

-- Still one reaction per user and message (the primary key); existing rows are hearts.
alter table chat_message_reactions add column emoji varchar(16) not null default U&'\2764\FE0F';
