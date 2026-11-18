# src/main/java/com/erg/ergspringboot/authorization/internal/access/AuthorizationAccessQueryUseCase.java

- AuthorizationAccessQueryUseCase · class · L13-L24 — @Service public class AuthorizationAccessQueryUseCase
- AuthorizationAccessQueryUseCase · method · L16-L16 — public AuthorizationAccessQueryUseCase(UserAuthorizationPort accounts)
- listOverrides · method · L17-L17 — @Transactional(readOnly=true) public List<PermissionOverrideResponse> listOverrides(String userId,String tenant)
- effective · method · L18-L18 — @Transactional(readOnly=true) public EffectivePermissionsResponse effective(String userId,String tenant)
- feature · method · L19-L19 — @Transactional(readOnly=true) public FeatureConfigResponse feature(String userId,String tenant)
- preview · method · L20-L20 — @Transactional(readOnly=true) public PreviewChangesResponse preview(String userId,PreviewChangesRequest request,String tenant)
- override · method · L21-L21 — private PermissionOverrideResponse override(UserPermissionOverrideProjection o)
- scoped · method · L22-L22 — private UserAuthorizationProjection scoped(String id,String tenant)
- normalize · method · L23-L23 — private String normalize(String value)
