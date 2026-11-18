# src/main/java/com/erg/ergspringboot/lms/authorization/LmsClassRead.java

- LmsClassRead · interface · L4-L6 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.class.read', 'lms.manage', '*')") public @interface LmsClassRead
