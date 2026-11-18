# src/main/java/com/erg/ergspringboot/lms/authorization/LmsAssignmentProgressRead.java

- LmsAssignmentProgressRead · interface · L4-L6 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.progress.read', 'lms.grade.read', 'lms.manage', '*')") public @interface LmsAssignmentProgressRead
