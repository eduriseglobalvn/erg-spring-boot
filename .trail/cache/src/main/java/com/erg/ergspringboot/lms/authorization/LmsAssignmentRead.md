# src/main/java/com/erg/ergspringboot/lms/authorization/LmsAssignmentRead.java

- LmsAssignmentRead · interface · L4-L6 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.read', '*')") public @interface LmsAssignmentRead
