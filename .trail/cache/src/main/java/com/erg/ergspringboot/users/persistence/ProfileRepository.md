# src/main/java/com/erg/ergspringboot/users/persistence/ProfileRepository.java

- ProfileRepository · interface · L7-L12 — public interface ProfileRepository extends JpaRepository<Profile, String>
- findByUserId · method · L9-L9 — Optional<Profile> findByUserId(String userId);
- deleteByUserId · method · L11-L11 — void deleteByUserId(String userId);
