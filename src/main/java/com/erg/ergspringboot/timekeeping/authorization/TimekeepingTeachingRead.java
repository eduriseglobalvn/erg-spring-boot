package com.erg.ergspringboot.timekeeping.authorization;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/** The teaching-hours sheets: whoever approves them, or a role that may only look. */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, "
        + "'timekeeping.teaching.read', 'timekeeping.approve', 'timekeeping.manage', '*')")
public @interface TimekeepingTeachingRead {
}
