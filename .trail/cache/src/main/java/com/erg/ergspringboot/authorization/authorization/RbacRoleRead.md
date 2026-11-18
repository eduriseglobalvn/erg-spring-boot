# src/main/java/com/erg/ergspringboot/authorization/authorization/RbacRoleRead.java

- RbacRoleRead · interface · L10-L14 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'rbac.role.read', '*')") public @interface RbacRoleRead
