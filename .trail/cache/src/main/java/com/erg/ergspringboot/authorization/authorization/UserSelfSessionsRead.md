# src/main/java/com/erg/ergspringboot/authorization/authorization/UserSelfSessionsRead.java

- UserSelfSessionsRead · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'account.self.sessions.read', 'account.self.read', 'profile.self', '*')") public @interface UserSelfSessionsRead
