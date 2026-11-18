# src/main/java/com/erg/ergspringboot/lms/authorization/LmsAssignmentCreate.java

- LmsAssignmentCreate · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.create', '*')") public @interface LmsAssignmentCreate
