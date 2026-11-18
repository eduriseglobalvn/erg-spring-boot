# src/main/java/com/erg/ergspringboot/authorization/authorization/UserSelfPasswordChange.java

- UserSelfPasswordChange · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'account.self.password.change', 'profile.self', '*')") public @interface UserSelfPasswordChange
