# src/test/java/com/erg/ergspringboot/notifications/internal/LmsNotificationEventPublisherTest.java

- LmsNotificationEventPublisherTest · class · L19-L117 — @ExtendWith(MockitoExtension.class) class LmsNotificationEventPublisherTest
- assignmentCreated_enqueuesCommandWithCorrectArgs · method · L41-L58 — @Test void assignmentCreated_enqueuesCommandWithCorrectArgs()
- assignmentCreated_doesNotEnqueueWhenStudentIdsIsEmpty · method · L60-L64 — @Test void assignmentCreated_doesNotEnqueueWhenStudentIdsIsEmpty()
- assignmentCreated_propagatesFailureSoTheModuleEventIsRedelivered · method · L66-L71 — @Test void assignmentCreated_propagatesFailureSoTheModuleEventIsRedelivered()
- assignmentDueSoon_enqueuesCommandWithCorrectArgs · method · L73-L82 — @Test void assignmentDueSoon_enqueuesCommandWithCorrectArgs()
- assignmentOverdue_enqueuesCommandWithCorrectArgs · method · L84-L92 — @Test void assignmentOverdue_enqueuesCommandWithCorrectArgs()
- attemptSubmitted_enqueuesCommandWithCorrectArgs · method · L94-L105 — @Test void attemptSubmitted_enqueuesCommandWithCorrectArgs()
- supportNeededLowScore_enqueuesCommandWithCorrectArgs · method · L107-L116 — @Test void supportNeededLowScore_enqueuesCommandWithCorrectArgs()
