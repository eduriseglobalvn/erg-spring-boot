# src/main/java/com/erg/ergspringboot/authorization/internal/catalog/AuthorizationPermissionCatalogUseCase.java

- AuthorizationPermissionCatalogUseCase · class · L18-L32 — @Service public class AuthorizationPermissionCatalogUseCase
- AuthorizationPermissionCatalogUseCase · method · L23-L23 — public AuthorizationPermissionCatalogUseCase(PermissionRepository permissions,RoleRepository roles,UserPermissionOverrideRepository overrides)
- setPermissionBindingRepository · method · L24-L24 — @Autowired(required=false) public void setPermissionBindingRepository(PermissionBindingRepository value)
- setPermissionGroupRepository · method · L24-L24 — @Autowired(required=false) public void setPermissionGroupRepository(PermissionGroupRepository value)
- list · method · L25-L25 — @Transactional(readOnly=true) @Cacheable(cacheNames="authorizationPermissions",key="'all'") public List<PermissionResponse> list()
- search · method · L26-L26 — @Transactional(readOnly=true) public PermissionPageResponse search(Integer page,Integer limit,String search,String group,String portal,String status,Boolean used)
- get · method · L27-L27 — @Transactional(readOnly=true) public PermissionResponse get(String id)
- groups · method · L28-L28 — @Transactional(readOnly=true) @Cacheable(cacheNames="authorizationPermissions",key="'groups'") public List<PermissionGroupResponse> groups()
- map · method · L29-L29 — private List<PermissionResponse> map(List<Permission> values)
- response · method · L30-L30 — private PermissionResponse response(Permission p,List<Role> rs,List<PermissionBinding> bs,List<UserPermissionOverride> os)
- trim · method · L31-L31 — private String trim(String v)
