# src/main/java/com/erg/ergspringboot/users/persistence/authorization/UserPermissionOverrideRepository.java

- UserPermissionOverrideRepository · interface · L8-L15 — public interface UserPermissionOverrideRepository extends JpaRepository<UserPermissionOverride, String>
- deleteByUserId · method · L10-L10 — void deleteByUserId(String userId);
- findByUserId · method · L12-L12 — List<UserPermissionOverride> findByUserId(String userId);
- findByPermissionIn · method · L14-L14 — List<UserPermissionOverride> findByPermissionIn(Collection<String> permissions);
