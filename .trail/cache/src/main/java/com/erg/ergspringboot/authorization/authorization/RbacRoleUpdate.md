# src/main/java/com/erg/ergspringboot/authorization/authorization/RbacRoleUpdate.java

- RbacRoleUpdate · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'rbac.role.update', '*')") public @interface RbacRoleUpdate
