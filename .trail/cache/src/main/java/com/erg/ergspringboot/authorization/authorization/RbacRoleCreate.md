# src/main/java/com/erg/ergspringboot/authorization/authorization/RbacRoleCreate.java

- RbacRoleCreate · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'rbac.role.create', '*')") public @interface RbacRoleCreate
