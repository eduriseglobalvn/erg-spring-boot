# src/main/java/com/erg/ergspringboot/lms/authorization/LmsResourceRead.java

- LmsResourceRead · interface · L4-L6 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.resource.read', 'content.resource.read', 'content.manage', '*')") public @interface LmsResourceRead
