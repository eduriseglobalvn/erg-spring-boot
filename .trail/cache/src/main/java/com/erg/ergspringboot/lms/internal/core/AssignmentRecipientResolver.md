# src/main/java/com/erg/ergspringboot/lms/internal/core/AssignmentRecipientResolver.java

- AssignmentRecipientResolver · class · L17-L103 — final class AssignmentRecipientResolver
- AssignmentRecipientResolver · method · L26-L30 — AssignmentRecipientResolver(StudentRepository studentRepository, StudentGroupMemberRepository studentGroupMemberRepository)
- resolveRecipients · method · L32-L60 — List<Student> resolveRecipients(String tenantId, String mode, String classId, String groupId, List<String> studentIds)
- findStudentsByIds · method · L62-L74 — private List<Student> findStudentsByIds(String tenantId, Set<String> ids)
- primaryClassId · method · L76-L86 — String primaryClassId(String mode, String classId, List<Student> recipients)
- normalizeMode · method · L88-L98 — String normalizeMode(String mode)
- blankToNull · method · L100-L102 — private String blankToNull(String value)
