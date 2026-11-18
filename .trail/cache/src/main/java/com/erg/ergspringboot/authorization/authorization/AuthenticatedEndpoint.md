# src/main/java/com/erg/ergspringboot/authorization/authorization/AuthenticatedEndpoint.java

- AuthenticatedEndpoint · interface · L7-L9 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("isAuthenticated()") public @interface AuthenticatedEndpoint
