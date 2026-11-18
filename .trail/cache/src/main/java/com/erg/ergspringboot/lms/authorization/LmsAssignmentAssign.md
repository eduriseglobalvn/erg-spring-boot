# src/main/java/com/erg/ergspringboot/lms/authorization/LmsAssignmentAssign.java

- LmsAssignmentAssign · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.assign', '*')") public @interface LmsAssignmentAssign
