# src/main/java/com/erg/ergspringboot/authorization/authorization/UserSelfRead.java

- UserSelfRead · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'account.self.read', 'profile.self', '*')") public @interface UserSelfRead
