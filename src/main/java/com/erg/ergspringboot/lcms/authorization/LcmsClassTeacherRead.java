package com.erg.ergspringboot.lcms.authorization;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/** Who teaches which class of a school: whoever assigns them, or a role that may only look. */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.class_teacher.read', 'lms.class.manage', '*')")
public @interface LcmsClassTeacherRead {
}
