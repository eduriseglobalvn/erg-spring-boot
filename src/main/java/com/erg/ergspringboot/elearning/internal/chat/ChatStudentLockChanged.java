package com.erg.ergspringboot.elearning.internal.chat;

/** One student's own chat lock was set or lifted. */
public record ChatStudentLockChanged(String tenantId, String userId) {
}
