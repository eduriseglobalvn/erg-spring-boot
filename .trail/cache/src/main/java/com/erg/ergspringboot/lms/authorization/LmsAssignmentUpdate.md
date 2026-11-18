# src/main/java/com/erg/ergspringboot/lms/authorization/LmsAssignmentUpdate.java

- LmsAssignmentUpdate · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.update', '*')") public @interface LmsAssignmentUpdate
