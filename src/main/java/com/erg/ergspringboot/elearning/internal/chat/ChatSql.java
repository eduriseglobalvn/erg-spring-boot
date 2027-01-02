package com.erg.ergspringboot.elearning.internal.chat;

/** The SQL fragments {@link ChatService} builds its reads from. */
final class ChatSql {

    /**
     * Conversation {@code c} is a private chat or group with only students in it: hidden from them since 31/12/2026
     * (owner decision). The rows stay, as homeroom teachers still handle reports of those messages.
     */
    static final String STUDENTS_ONLY = """
             (c.kind in ('DIRECT', 'GROUP') and not exists (select 1 from chat_participants o
                where o.tenant_id = c.tenant_id and o.conversation_id = c.id and o.role <> 'STUDENT'))
            """;

    static final String CONVERSATION_SELECT = """
            select c.id, c.kind, c.support_status, c.assignee_user_id, c.created_by, c.last_message_at, c.title
            from chat_conversations c
            """;

    static final String MESSAGE_SELECT = """
            select m.id, m.conversation_id, m.sender_id, m.body, m.attachment_ids::text attachment_ids, m.link::text link,
                   m.created_at, m.hidden_at is not null hidden,
                   (select coalesce(json_agg(json_build_object('id', a.id, 'url', a.url, 'width', a.width,
                            'height', a.height) order by x.ord), '[]')::text
                      from jsonb_array_elements_text(m.attachment_ids) with ordinality x(id, ord)
                      join media_assets a on a.tenant_id = m.tenant_id and a.id = x.id) attachments,
                   (select count(*) from chat_message_reactions r
                     where r.tenant_id = m.tenant_id and r.message_id = m.id) heart_count,
                   exists (select 1 from chat_message_reactions r
                     where r.tenant_id = m.tenant_id and r.message_id = m.id and r.user_id = :userId) hearted,
                   (select coalesce(json_agg(json_build_object('emoji', g.emoji, 'count', g.n)
                            order by g.n desc, g.emoji), '[]')::text
                      from (select r.emoji, count(*) n from chat_message_reactions r
                             where r.tenant_id = m.tenant_id and r.message_id = m.id group by r.emoji) g) reactions,
                   (select r.emoji from chat_message_reactions r
                     where r.tenant_id = m.tenant_id and r.message_id = m.id and r.user_id = :userId) my_reaction
            from chat_messages m
            where m.tenant_id = :tenantId
            """;

    /** The messages of others after the caller's read position, per participant row. */
    static final String UNREAD = """
            from chat_participants p
            join chat_messages m on m.tenant_id = p.tenant_id and m.conversation_id = p.conversation_id
              and m.sender_id <> p.user_id
            left join chat_messages r on r.tenant_id = p.tenant_id and r.id = p.last_read_message_id
            where p.tenant_id = :tenantId and p.user_id = :userId
              and (r.id is null or (m.created_at, m.id) > (r.created_at, r.id))
              and m.created_at >= coalesce(r.created_at, '-infinity') -- the same bound, as the index can seek to it
            """;

    private ChatSql() {
    }
}
