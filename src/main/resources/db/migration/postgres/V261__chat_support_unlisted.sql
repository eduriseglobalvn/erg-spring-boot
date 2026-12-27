-- True: the account keeps its role but is not one of the «IT hỗ trợ» people (not listed, not told of tickets).
alter table chat_user_settings add column support_unlisted boolean not null default false;
