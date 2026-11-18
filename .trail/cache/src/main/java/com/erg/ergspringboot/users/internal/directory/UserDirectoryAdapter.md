# src/main/java/com/erg/ergspringboot/users/internal/directory/UserDirectoryAdapter.java

- UserDirectoryAdapter · class · L17-L70 — @Service public final class UserDirectoryAdapter implements UserDirectoryPort
- UserDirectoryAdapter · method · L22-L24 — public UserDirectoryAdapter(UserRepository users)
- findCalendarTeachersByTenant · method · L26-L29 — @Override public List<UserAccountProjection> findCalendarTeachersByTenant(String tenantId, Pageable pageable)
- findCalendarTeachersByTenant · method · L31-L34 — @Override public List<UserAccountProjection> findCalendarTeachersByTenant(String tenantId)
- findCalendarTeachersByTenantAndSchoolIds · method · L36-L40 — @Override public List<UserAccountProjection> findCalendarTeachersByTenantAndSchoolIds( String tenantId, Collection<String> schoolIds, Pageable pageable)
- findCalendarTeachersByTenantAndSchoolIds · method · L42-L46 — @Override public List<UserAccountProjection> findCalendarTeachersByTenantAndSchoolIds( String tenantId, Collection<String> schoolIds)
- findByTenantIdAndIds · method · L48-L54 — @Override public List<UserAccountProjection> findByTenantIdAndIds(String tenantId, Collection<String> ids)
- map · method · L56-L64 — private List<UserAccountProjection> map(List<User> values, String tenantId)
- map · method · L66-L69 — private UserAccountProjection map(User value, String tenantId)
