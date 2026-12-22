package com.erg.ergspringboot.elearning.internal.chat;

/** Someone a user may message. {@code academicClassId} is the class they share; {@code role} is STUDENT|TEACHER|STAFF. */
public record ChatContact(String userId, String displayName, String role, String academicClassId, String classLabel) {
}
