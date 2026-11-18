# src/main/java/com/erg/ergspringboot/authorization/authorization/UserSelfUpdate.java

- UserSelfUpdate · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'account.self.update', 'profile.self', '*')") public @interface UserSelfUpdate
