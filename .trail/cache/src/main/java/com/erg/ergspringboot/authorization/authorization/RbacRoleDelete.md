# src/main/java/com/erg/ergspringboot/authorization/authorization/RbacRoleDelete.java

- RbacRoleDelete · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'rbac.role.delete', '*')") public @interface RbacRoleDelete
