# src/main/java/com/erg/ergspringboot/audit/internal/AuditRedactionPolicy.java

- AuditRedactionPolicy · class · L33-L155 — @Component public class AuditRedactionPolicy
- AuditRedactionPolicy · method · L50-L52 — public AuditRedactionPolicy()
- AuditRedactionPolicy · method · L54-L59 — public AuditRedactionPolicy(String hmacSecret)
- AuditRedactionPolicy · method · L61-L67 — @Autowired public AuditRedactionPolicy( @Value("${erg.audit.redaction.hmac-secret:${AUDIT_REDACTION_HMAC_SECRET:}}") String hmacSecret, Environment environment )
- resolveSecret · method · L69-L79 — private static String resolveSecret(String configured, Environment environment)
- redact · method · L81-L89 — public Map<String, Object> redact(Map<String, Object> input)
- sanitize · method · L91-L118 — private Object sanitize(Object value, int depth, String key)
- isSecret · method · L120-L125 — private boolean isSecret(String key)
- isPii · method · L127-L132 — private boolean isPii(String key)
- normalizeKey · method · L134-L136 — private String normalizeKey(String key)
- truncate · method · L138-L142 — private String truncate(String value)
- hash · method · L144-L154 — private String hash(Object value)
