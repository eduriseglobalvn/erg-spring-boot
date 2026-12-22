package com.erg.ergspringboot.elearning.authorization;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Chat: students (write_self), teachers (moderate) and support staff. Who may write whom is checked in the module.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, "
        + "'elearning.discussion.write_self', 'elearning.discussion.moderate', 'support.ticket.manage', '*')")
public @interface ElearningChatAccess {
}
