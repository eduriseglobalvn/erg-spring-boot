# src/main/java/com/erg/ergspringboot/audit/authorization/AuditManage.java

- AuditManage · interface · L11-L16 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'audit.manage')") public @interface AuditManage
