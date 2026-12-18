package com.erg.ergspringboot.elearning.authorization;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/** Teachers ask (discussion moderators), the system staff answer; the service separates the two. */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'elearning.discussion.moderate', 'support.ticket.manage', '*')")
public @interface ElearningSupportTicketAccess {
}
