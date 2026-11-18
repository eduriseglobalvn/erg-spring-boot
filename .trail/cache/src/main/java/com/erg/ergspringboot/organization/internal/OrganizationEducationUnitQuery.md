# src/main/java/com/erg/ergspringboot/organization/internal/OrganizationEducationUnitQuery.java

- OrganizationEducationUnitQuery · class · L14-L42 — @Service public class OrganizationEducationUnitQuery
- OrganizationEducationUnitQuery · method · L19-L21 — public OrganizationEducationUnitQuery(EducationUnitRepository educationUnitRepository)
- list · method · L23-L35 — @Transactional(readOnly = true) @Cacheable(cacheNames = "organizationEducationUnits", key = "{#access.tenantId(), #access.scopeFingerprint()}") public EducationUnitListResponse list(UserAccessContext access)
- toResponse · method · L37-L41 — private EducationUnitResponse toResponse(EducationUnit unit)
