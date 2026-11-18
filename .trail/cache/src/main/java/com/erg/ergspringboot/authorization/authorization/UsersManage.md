# src/main/java/com/erg/ergspringboot/authorization/authorization/UsersManage.java

- UsersManage · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'users.manage', '*')") public @interface UsersManage
