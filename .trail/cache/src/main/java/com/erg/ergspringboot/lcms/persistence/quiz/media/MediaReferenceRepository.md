# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/media/MediaReferenceRepository.java

- MediaReferenceRepository · interface · L7-L10 — public interface MediaReferenceRepository extends JpaRepository<MediaReference, String>
- findByMediaIdAndOwnerTypeAndOwnerId · method · L9-L9 — Optional<MediaReference> findByMediaIdAndOwnerTypeAndOwnerId(String mediaId, String ownerType, String ownerId);
