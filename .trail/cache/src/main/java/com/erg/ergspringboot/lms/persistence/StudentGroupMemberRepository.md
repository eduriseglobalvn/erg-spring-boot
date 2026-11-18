# src/main/java/com/erg/ergspringboot/lms/persistence/StudentGroupMemberRepository.java

- StudentGroupMemberRepository · interface · L8-L17 — public interface StudentGroupMemberRepository extends JpaRepository<StudentGroupMember, StudentGroupMemberId>
- findByGroupIdAndTenantId · method · L10-L10 — List<StudentGroupMember> findByGroupIdAndTenantId(String groupId, String tenantId);
- findByTenantIdAndGroupIdIn · method · L12-L12 — List<StudentGroupMember> findByTenantIdAndGroupIdIn(String tenantId, Collection<String> groupIds);
- findByTenantIdAndGroupIdIn · method · L14-L14 — List<StudentGroupMember> findByTenantIdAndGroupIdIn(String tenantId, Collection<String> groupIds, Pageable pageable);
- deleteByGroupIdAndTenantId · method · L16-L16 — void deleteByGroupIdAndTenantId(String groupId, String tenantId);
