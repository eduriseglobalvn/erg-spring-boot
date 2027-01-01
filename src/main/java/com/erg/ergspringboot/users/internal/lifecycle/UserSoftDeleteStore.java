package com.erg.ergspringboot.users.internal.lifecycle;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Soft-delete markers of {@code users} (columns added by V161). Kept out of the entity on purpose. */
@Component
public class UserSoftDeleteStore {
    private final JdbcTemplate jdbc;

    public UserSoftDeleteStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void mark(Collection<String> userIds, OffsetDateTime deletedAt, OffsetDateTime purgeAfter) {
        userIds.forEach(id -> jdbc.update("update users set deleted_at = ?, purge_after = ? where id = ?",
                deletedAt, purgeAfter, id));
    }

    /** The end of the restore window, or empty when the account was never soft-deleted or was already purged. */
    public Optional<OffsetDateTime> purgeAfter(String userId) {
        return jdbc.queryForList("select purge_after from users where id = ? and purge_after is not null",
                OffsetDateTime.class, userId).stream().findFirst();
    }

    public void restore(String userId) {
        jdbc.update("update users set deleted_at = null, purge_after = null where id = ?", userId);
    }

    public List<String> dueForPurge(OffsetDateTime now) {
        return jdbc.queryForList("select id from users where status = 'DELETED' and purge_after is not null"
                + " and purge_after <= ? order by purge_after limit 500", String.class, now);
    }

    /**
     * Permanent delete: the row stays (attempts, assignments, timetable, audit keep pointing at it) but everything that
     * would let it sign in, receive pushes, hold an identifier or still appear as a class's teacher goes.
     */
    public void purgeNow(String userId, String actorUserId, OffsetDateTime at) {
        jdbc.update("update users set deleted_at = ?, purge_after = null where id = ?", at, userId);
        jdbc.update("update user_role_assignments set revoked_at = ?, revoked_by = ?, revoke_reason = 'account_purged',"
                + " updated_at = ? where user_id = ? and revoked_at is null", at, actorUserId, at, userId);
        jdbc.update("delete from iam_group_members where user_id = ?", userId);
        jdbc.update("delete from user_identity_links where user_id = ?", userId);
        jdbc.update("delete from notification_device_registrations where user_id = ?", userId);
        jdbc.update("delete from class_teachers where teacher_user_id = ?", userId);
        jdbc.update("update academic_classes set homeroom_teacher_id = null, updated_at = ? where homeroom_teacher_id = ?",
                at, userId);
        // employee_code is unique per tenant: free it for a new hire, and drop the personal fields of the profile.
        jdbc.update("update employee_profiles set employee_code = 'DELETED-' || user_id, emergency_contact = '{}'::jsonb,"
                + " experience_summary = null, work_location = null, updated_at = ? where user_id = ?", at, userId);
    }

    /** Called once the account is anonymised: it can no longer be restored. */
    public void finishPurge(String userId) {
        jdbc.update("update users set purge_after = null where id = ?", userId);
    }
}
