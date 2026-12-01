package com.erg.ergspringboot.users;

import java.time.OffsetDateTime;

public interface AccountMailSender {

    void sendTeacherInvite(String recipient, String fullName, String temporaryCredential);

    /** An administrator rotated the temporary password of an account that already exists. */
    void sendCredentialReset(String recipient, String fullName, String temporaryCredential);

    void sendRecoveryEmailCode(String recipient, String fullName, String code);

    /** Tells the owner their password changed, so a change they did not make gets noticed. */
    void sendPasswordChanged(String recipient, String fullName, OffsetDateTime changedAt);
}
