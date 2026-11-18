# src/main/java/com/erg/ergspringboot/learningoutcomes/LearningOutcomesPort.java

- LearningOutcomesPort · interface · L20-L60 — public interface LearningOutcomesPort
- paths · method · L21-L21 — List<LearningPathResponse> paths(UserAccessContext access, String status, String educationUnitId, String classId);
- createPath · method · L23-L24 — LearningPathResponse createPath(UserAccessContext access, CreateLearningPathRequest request, String idempotencyKey, String correlationId);
- publishPath · method · L26-L27 — LearningPathResponse publishPath(UserAccessContext access, String pathId, long expectedVersion, String idempotencyKey, String correlationId);
- addNode · method · L29-L30 — PathNodeResponse addNode(UserAccessContext access, String pathId, AddPathNodeRequest request, String idempotencyKey, String correlationId);
- path · method · L32-L32 — PathDetailResponse path(UserAccessContext access, String pathId);
- createCompetency · method · L34-L35 — CompetencyResponse createCompetency(UserAccessContext access, CreateCompetencyRequest request, String idempotencyKey, String correlationId);
- competency · method · L37-L37 — CompetencyResponse competency(UserAccessContext access, String competencyId);
- competencies · method · L39-L39 — List<CompetencyResponse> competencies(UserAccessContext access, String educationUnitId);
- recordAttainment · method · L41-L42 — AttainmentResponse recordAttainment(UserAccessContext access, RecordAttainmentRequest request, String idempotencyKey, String correlationId);
- attainments · method · L44-L44 — List<AttainmentResponse> attainments(UserAccessContext access, String learnerId);
- evaluateCompletion · method · L46-L47 — CompletionResponse evaluateCompletion(UserAccessContext access, String learningPathId, EvaluateCompletionRequest request, String idempotencyKey, String correlationId);
- completions · method · L49-L49 — List<CompletionResponse> completions(UserAccessContext access, String learnerId);
- issueCertificate · method · L51-L52 — CertificateResponse issueCertificate(UserAccessContext access, IssueCertificateRequest request, String idempotencyKey, String correlationId);
- revokeCertificate · method · L54-L55 — CertificateResponse revokeCertificate(UserAccessContext access, String certificateId, RevokeCertificateRequest request, String idempotencyKey, String correlationId);
- verifyCertificate · method · L57-L57 — CertificateResponse verifyCertificate(UserAccessContext access, String verificationId);
- certificates · method · L59-L59 — List<CertificateResponse> certificates(UserAccessContext access, String learnerId);
