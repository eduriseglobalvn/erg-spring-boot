# src/main/java/com/erg/ergspringboot/authorization/authorization/RbacPermissionRead.java

- RbacPermissionRead · interface · L6-L8 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'rbac.permission.read', '*')") public @interface RbacPermissionRead
