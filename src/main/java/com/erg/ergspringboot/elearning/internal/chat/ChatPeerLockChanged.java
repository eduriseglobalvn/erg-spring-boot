package com.erg.ergspringboot.elearning.internal.chat;

/** Chat between students was locked or opened somewhere. {@code teacherId}: the teacher who did it in a class of theirs; null for an admin. */
public record ChatPeerLockChanged(String tenantId, String teacherId) {
}
