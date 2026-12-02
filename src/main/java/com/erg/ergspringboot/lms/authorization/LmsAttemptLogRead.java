package com.erg.ergspringboot.lms.authorization;
import java.lang.annotation.*; import org.springframework.security.access.prepost.PreAuthorize;
/** The learner's own attempt log, or a teacher's read of a learner's; the use case narrows which. */
@Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.read_self', 'lms.grade.read',"
        + " 'lms.assignment.progress.read', 'lms.manage', '*')")
public @interface LmsAttemptLogRead { }
