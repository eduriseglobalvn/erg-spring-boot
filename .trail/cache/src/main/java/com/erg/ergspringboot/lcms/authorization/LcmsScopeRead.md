# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsScopeRead.java

- LcmsScopeRead · interface · L4-L6 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.scope.read', '*')") public @interface LcmsScopeRead
