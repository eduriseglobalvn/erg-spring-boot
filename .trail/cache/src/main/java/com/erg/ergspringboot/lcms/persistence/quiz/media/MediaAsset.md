# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/media/MediaAsset.java

- MediaAsset · class · L18-L63 — @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) @Entity @Table( name = "media_assets", indexes = { @Index(name = "idx_media_assets_tenant_status", columnList = "tenant_id, status") } ) public class MediaAsset extends BaseEntity
