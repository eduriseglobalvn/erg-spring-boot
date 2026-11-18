# src/main/java/com/erg/ergspringboot/lms/internal/seed/LmsAccountBootstrapSeedService.java

- LmsAccountBootstrapSeedService · class · L19-L150 — @Service public class LmsAccountBootstrapSeedService
- LmsAccountBootstrapSeedService · method · L37-L49 — public LmsAccountBootstrapSeedService( UserRepository userRepository, RoleRepository roleRepository, PermissionRepository permissionRepository, EducationUnitRepository educationUnitRepository, UserAccessScopeRepository userAccessScopeRepository )
- seedAccountHierarchy · method · L51-L98 — @Transactional("postgresTransactionManager") public void seedAccountHierarchy()
- upsertPermission · method · L100-L113 — private Permission upsertPermission(String id, String name, String groupName, String label)
- upsertEducationUnit · method · L115-L129 — private EducationUnit upsertEducationUnit(String id, String name, String slug, String type, String parentId, String description)
- setEducationUnitLogo · method · L131-L136 — private void setEducationUnitLogo(String id, String logoUrl)
- upsertAccessScope · method · L138-L149 — private void upsertAccessScope(String id, User user, String educationUnitId, String modules, String role)
