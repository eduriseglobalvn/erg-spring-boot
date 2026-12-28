package com.erg.ergspringboot.lcms.authorization;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Reporting that a student left, and taking the report back. Teachers hold lms.student_group.update (the same gate as
 * resetting a student password); the class scope check in the service limits them to their own classes.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.student.manage', 'lms.class.manage', 'lms.student_group.update', '*')")
public @interface LcmsStudentWithdrawalReport {}
