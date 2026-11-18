# src/main/java/com/erg/ergspringboot/learningoutcomes/internal/OutcomeVisibilityPolicy.java

- OutcomeVisibilityPolicy · class · L23-L80 — @Component public class OutcomeVisibilityPolicy
- tenant · method · L26-L31 — String tenant(UserAccessContext access)
- ensureLearnerAccess · method · L33-L37 — void ensureLearnerAccess(UserAccessContext access, String learnerId)
- hasManagePermission · method · L39-L45 — boolean hasManagePermission()
- ensureScope · method · L47-L51 — void ensureScope(UserAccessContext access, String educationUnitId, String classId)
- canSee · method · L53-L56 — boolean canSee(UserAccessContext access, LearningPath path)
- visibleAttainment · method · L58-L69 — boolean visibleAttainment(UserAccessContext access, Map<String, LearningPath> pathById, CompetencyAttainment attainment)
- visibleCertificate · method · L71-L75 — boolean visibleCertificate(UserAccessContext access, Map<String, LearningPath> pathById, OutcomeCertificate certificate)
- normalizePermission · method · L77-L79 — private String normalizePermission(String permission)
