# src/main/java/com/erg/ergspringboot/lms/authorization/LmsAssignmentDelete.java

- LmsAssignmentDelete · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.delete', '*')") public @interface LmsAssignmentDelete
