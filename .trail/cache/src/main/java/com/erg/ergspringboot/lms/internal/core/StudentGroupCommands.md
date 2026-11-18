# src/main/java/com/erg/ergspringboot/lms/internal/core/StudentGroupCommands.java

- StudentGroupCommands · class · L25-L136 — @Service @Transactional(value = "postgresTransactionManager") public class StudentGroupCommands
- StudentGroupCommands · method · L32-L38 — public StudentGroupCommands( StudentGroupRepository studentGroupRepository, StudentGroupMemberRepository studentGroupMemberRepository )
- createGroup · method · L40-L77 — @CacheEvict(cacheNames = "lmsStudentGroups", allEntries = true) public StudentGroupResponse createGroup(String tenantId, String userId, StudentGroupRequest request)
- updateGroup · method · L79-L123 — @CacheEvict(cacheNames = "lmsStudentGroups", allEntries = true) public StudentGroupResponse updateGroup(String tenantId, String groupId, StudentGroupRequest request)
- deleteGroup · method · L125-L131 — @CacheEvict(cacheNames = "lmsStudentGroups", allEntries = true) public void deleteGroup(String tenantId, String groupId)
- blankToNull · method · L133-L135 — private String blankToNull(String value)
