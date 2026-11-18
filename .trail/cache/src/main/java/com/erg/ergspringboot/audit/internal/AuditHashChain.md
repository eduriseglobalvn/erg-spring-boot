# src/main/java/com/erg/ergspringboot/audit/internal/AuditHashChain.java

- AuditHashChain · class · L16-L76 — @Component public class AuditHashChain
- AuditHashChain · method · L20-L22 — public AuditHashChain(ObjectMapper objectMapper)
- hash · method · L24-L44 — public String hash(AuditEvent event)
- canonicalValue · method · L46-L55 — @SuppressWarnings("unchecked") private Object canonicalValue(Object value)
- instant · method · L57-L59 — private String instant(OffsetDateTime value)
- put · method · L61-L63 — private void put(Map<String, Object> target, String key, Object value)
- sha256 · method · L65-L75 — private String sha256(String value)
