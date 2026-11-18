# src/main/java/com/erg/ergspringboot/lms/authorization/LmsAssignmentReadSelf.java

- LmsAssignmentReadSelf · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.read_self', '*')") public @interface LmsAssignmentReadSelf
