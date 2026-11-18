# src/main/java/com/erg/ergspringboot/audit/authorization/AuditExport.java

- AuditExport · interface · L11-L16 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'audit.export', 'audit.manage')") public @interface AuditExport
