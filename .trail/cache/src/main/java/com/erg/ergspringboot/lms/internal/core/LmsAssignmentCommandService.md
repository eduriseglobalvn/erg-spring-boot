# src/main/java/com/erg/ergspringboot/lms/internal/core/LmsAssignmentCommandService.java

- LmsAssignmentCommandService · class · L52-L327 — @Service @Transactional(value = "postgresTransactionManager") public class LmsAssignmentCommandService
- LmsAssignmentCommandService · method · L67-L83 — @Autowired public LmsAssignmentCommandService( AssignmentRepository assignmentRepository, AssignmentResourceRepository resourceRepository, AssignmentRecipientRepository recipientRepository, StudentGroupMemberRepository studentGroupMemberRepository, StudentRepository studentRepository, QuizVersionRepository quizVersionRepository, LmsReadCacheInvalidator caches, LmsAssignmentAccessPolicy policy, ObjectProvider<LmsSyncOperationService> sync, ApplicationEventPublisher events )
- LmsAssignmentCommandService · method · L86-L107 — public LmsAssignmentCommandService( AssignmentRepository assignmentRepository, AssignmentResourceRepository resourceRepository, AssignmentRecipientRepository recipientRepository, StudentGroupMemberRepository studentGroupMemberRepository, StudentRepository studentRepository, QuizVersionRepository quizVersionRepository, LmsReadCacheInvalidator caches, LmsAssignmentAccessPolicy policy, LmsSyncOperationService sync, ApplicationEventPublisher events )
- create · method · L109-L166 — public CreateAssignmentResponse create(UserAccessContext access, String idempotencyKey, CreateAssignmentRequest request)
- updateRecipients · method · L168-L194 — public CreateAssignmentResponse updateRecipients(UserAccessContext access, String assignmentId, UpdateRecipientsRequest request)
- updateAssignment · method · L196-L229 — public void updateAssignment(UserAccessContext access, String assignmentId, UpdateAssignmentRequest request)
- delete · method · L231-L239 — public void delete(UserAccessContext access, String assignmentId)
- ensureRecipientScope · method · L242-L255 — private void ensureRecipientScope(String tenantId, List<Student> recipients, UserAccessContext access)
- persistResources · method · L257-L282 — private List<AssignmentResource> persistResources(String tenantId, String assignmentId, List<String> quizIds)
- persistRecipients · method · L284-L297 — private void persistRecipients(String tenantId, String assignmentId, String classId, String mode, List<Student> recipients)
- describe · method · L299-L306 — private CreateAssignmentResponse describe(Assignment assignment)
- toResourceResponses · method · L308-L313 — private List<AssignmentResourceResponse> toResourceResponses(List<AssignmentResource> resources)
- requireAssignment · method · L315-L322 — private Assignment requireAssignment(String tenantId, String assignmentId)
- blankToNull · method · L324-L326 — private String blankToNull(String value)
