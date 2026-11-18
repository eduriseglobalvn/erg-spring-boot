# src/main/java/com/erg/ergspringboot/audit/AuditQuery.java

- AuditQuery · struct · L6-L34 — public record AuditQuery( OffsetDateTime from, OffsetDateTime to, String actorId, String resourceType, String resourceId, AuditOutcome outcome, int page, int size )
- defaults · method · L27-L29 — public static AuditQuery defaults()
- blank · method · L31-L33 — private static String blank(String value)
