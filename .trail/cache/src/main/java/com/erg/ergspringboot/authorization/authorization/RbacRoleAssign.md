# src/main/java/com/erg/ergspringboot/authorization/authorization/RbacRoleAssign.java

- RbacRoleAssign · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'rbac.role.assign', '*')") public @interface RbacRoleAssign
