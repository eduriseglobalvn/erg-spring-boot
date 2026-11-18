# src/main/java/com/erg/ergspringboot/lms/authorization/LmsAttemptGrade.java

- LmsAttemptGrade · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.attempt.grade', 'lms.grade.write', 'lms.manage', '*')") public @interface LmsAttemptGrade
