# src/main/java/com/erg/ergspringboot/lms/internal/notification/LmsNotificationProjectionAdapter.java

- LmsNotificationProjectionAdapter · class · L14-L52 — @Component class LmsNotificationProjectionAdapter implements LmsNotificationProjection
- LmsNotificationProjectionAdapter · method · L21-L29 — LmsNotificationProjectionAdapter( AssignmentRepository assignments, AssignmentRecipientRepository recipients, StudentRepository students )
- assignmentAudience · method · L31-L45 — @Override @Transactional(value = "postgresTransactionManager", readOnly = true) public Optional<AssignmentAudience> assignmentAudience(String tenantId, String assignmentId)
- studentName · method · L47-L51 — @Override @Transactional(value = "postgresTransactionManager", readOnly = true) public Optional<String> studentName(String tenantId, String studentId)
