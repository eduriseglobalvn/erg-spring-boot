# src/main/java/com/erg/ergspringboot/audit/persistence/AuditEvent.java

- AuditEvent · class · L21-L70 — @Entity @Table(name = "audit_events", indexes = { @Index(name = "idx_audit_events_tenant_time", columnList = "tenant_id, occurred_at, id"), @Index(name = "idx_audit_events_retention", columnList = "retention_until, legal_hold") }) @Getter @Setter @NoArgsConstructor public class AuditEvent extends BaseEntity
