# src/main/java/com/erg/ergspringboot/audit/authorization/AuditRead.java

- AuditRead · interface · L11-L16 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'audit.read', 'audit.manage')") public @interface AuditRead
