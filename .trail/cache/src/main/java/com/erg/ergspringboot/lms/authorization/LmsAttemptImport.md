# src/main/java/com/erg/ergspringboot/lms/authorization/LmsAttemptImport.java

- LmsAttemptImport · interface · L4-L5 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.submit', 'lms.attempt.grade', 'lms.grade.write', 'lms.manage', '*')") public @interface LmsAttemptImport
