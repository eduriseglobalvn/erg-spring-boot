# src/main/java/com/erg/ergspringboot/users/persistence/authorization/PermissionBindingRepository.java

- PermissionBindingRepository · interface · L8-L16 — public interface PermissionBindingRepository extends JpaRepository<PermissionBinding, String>
- findByPermissionIdOrderBySurfaceTypeAscSurfaceIdentifierAsc · method · L10-L10 — List<PermissionBinding> findByPermissionIdOrderBySurfaceTypeAscSurfaceIdentifierAsc(String permissionId);
- findByPermissionIdAndEnforcedTrueOrderBySurfaceTypeAscSurfaceIdentifierAsc · method · L12-L12 — List<PermissionBinding> findByPermissionIdAndEnforcedTrueOrderBySurfaceTypeAscSurfaceIdentifierAsc(String permissionId);
- findByPermissionIdInOrderByPermissionIdAscSurfaceTypeAscSurfaceIdentifierAsc · method · L14-L15 — List<PermissionBinding> findByPermissionIdInOrderByPermissionIdAscSurfaceTypeAscSurfaceIdentifierAsc( Collection<String> permissionIds);
