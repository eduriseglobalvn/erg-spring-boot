# src/main/java/com/erg/ergspringboot/lms/authorization/LmsSubmit.java

- LmsSubmit · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.assignment.submit', '*')") public @interface LmsSubmit
