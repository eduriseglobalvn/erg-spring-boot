# src/main/java/com/erg/ergspringboot/users/persistence/authorization/RoleRepository.java

- RoleRepository · interface · L13-L44 — public interface RoleRepository extends JpaRepository<Role, String>
- findByNameInIgnoreCase · method · L15-L15 — List<Role> findByNameInIgnoreCase(Collection<String> names);
- findByNameIgnoreCase · method · L17-L17 — Optional<Role> findByNameIgnoreCase(String name);
- findAccessManagementRoleOptions · method · L19-L24 — @Query(""" select new com.erg.ergspringboot.users.persistence.authorization.projection.RoleOptionProjection(r.id, r.name) from Role r order by lower(r.name) asc, r.id asc """) List<RoleOptionProjection> findAccessManagementRoleOptions();
- findAccessManagementRoleOptions · method · L26-L31 — @Query(""" select new com.erg.ergspringboot.users.persistence.authorization.projection.RoleOptionProjection(r.id, r.name) from Role r order by lower(r.name) asc, r.id asc """) List<RoleOptionProjection> findAccessManagementRoleOptions(Pageable pageable);
- findAllWithPermissionsAndUsers · method · L35-L36 — @Query("select distinct role from Role role left join fetch role.permissions") List<Role> findAllWithPermissionsAndUsers();
- findAllWithPermissionsAndUsersByPermissionIds · method · L38-L43 — @Query(""" select distinct role from Role role join fetch role.permissions permission where permission.id in :permissionIds """) List<Role> findAllWithPermissionsAndUsersByPermissionIds(@Param("permissionIds") Collection<String> permissionIds);
