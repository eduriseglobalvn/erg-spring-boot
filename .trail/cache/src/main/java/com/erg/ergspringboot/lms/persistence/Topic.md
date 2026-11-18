# src/main/java/com/erg/ergspringboot/lms/persistence/Topic.java

- Topic · class · L20-L53 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "lms_topics", indexes = { @Index(name = "idx_lms_topics_tenant_level", columnList = "tenant_id, level_id"), @Index(name = "idx_lms_topics_tenant_status", columnList = "tenant_id, status") } ) public class Topic extends BaseEntity
