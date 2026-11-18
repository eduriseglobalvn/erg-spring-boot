# src/main/java/com/erg/ergspringboot/curriculum/internal/validation/CurriculumChainValidationUseCase.java

- CurriculumChainValidationUseCase · class · L16-L95 — @Service public class CurriculumChainValidationUseCase
- CurriculumChainValidationUseCase · method · L25-L34 — public CurriculumChainValidationUseCase( CurriculumSubjectRepository subjects, CurriculumLevelRepository levels, CurriculumTopicRepository topics, com.erg.ergspringboot.curriculum.internal.CurriculumReviewAccess reviewAccess)
- validate · method · L38-L57 — @Transactional(value = "postgresTransactionManager", readOnly = true) public CurriculumTopicResponse validate( String subjectId, String levelId, String topicId, UserAccessContext access)
- requireSubject · method · L59-L62 — private CurriculumSubject requireSubject(String id, String tenantId)
- requireLevel · method · L64-L67 — private CurriculumLevel requireLevel(String id, String tenantId)
- requireTopic · method · L69-L72 — private CurriculumTopic requireTopic(String id, String tenantId)
- requireActive · method · L74-L79 — private void requireActive(String status, String nodeType, String id)
- tenantId · method · L81-L83 — private String tenantId(UserAccessContext access)
- blankToNull · method · L85-L87 — private String blankToNull(String value)
- toTopicResponse · method · L89-L94 — private CurriculumTopicResponse toTopicResponse(CurriculumTopic topic, String subjectId)
