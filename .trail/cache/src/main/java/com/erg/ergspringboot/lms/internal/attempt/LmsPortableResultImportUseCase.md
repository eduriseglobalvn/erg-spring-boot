# src/main/java/com/erg/ergspringboot/lms/internal/attempt/LmsPortableResultImportUseCase.java

- LmsPortableResultImportUseCase · class · L32-L128 — @Service public class LmsPortableResultImportUseCase
- LmsPortableResultImportUseCase · method · L40-L43 — public LmsPortableResultImportUseCase(LmsAssignmentAccessPolicy policy, QuizRuntimePackageService packages, LmsAttemptService attempts, LmsAttemptUseCase attemptUseCase)
- importPortableResult · method · L45-L92 — @Transactional("postgresTransactionManager") public ImportedAttemptResponse importPortableResult(ImportPortableResultRequest request, String assignmentId, String idempotencyKey, UserAccessContext access)
- matchingAssignment · method · L94-L107 — private Assignment matchingAssignment(String tenant, String assignmentId, String quizId, QuizPackage pkg, Student student)
- response · method · L109-L112 — private ImportedAttemptResponse response(Attempt a, boolean duplicate)
- object · method · L114-L118 — @SuppressWarnings("unchecked") private static Map<String, Object> object(Object value)
- required · method · L120-L124 — private static String required(Object value)
- num · method · L126-L126 — private static double num(Double value)
- blank · method · L127-L127 — private static String blank(String value)
