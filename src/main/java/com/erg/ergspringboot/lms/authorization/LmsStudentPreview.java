package com.erg.ergspringboot.lms.authorization;
import java.lang.annotation.*; import org.springframework.security.access.prepost.PreAuthorize;
// "Xem như học sinh": teachers hold elearning.student.preview; the class scope check in the service limits them to their own classes.
@Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'elearning.student.preview', 'lms.student.manage',"
        + " 'lms.student_group.update', '*')")
public @interface LmsStudentPreview { }
