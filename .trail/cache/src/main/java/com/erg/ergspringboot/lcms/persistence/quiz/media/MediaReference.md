# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/media/MediaReference.java

- MediaReference · class · L17-L41 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "media_references", indexes = { @Index(name = "idx_media_references_owner", columnList = "tenant_id, owner_type, owner_id") } ) public class MediaReference extends BaseEntity
