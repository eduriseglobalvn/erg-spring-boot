# src/main/java/com/erg/ergspringboot/curriculum/internal/query/CurriculumTreeQueryUseCase.java

- CurriculumTreeQueryUseCase · class · L29-L204 — @Service public class CurriculumTreeQueryUseCase
- CurriculumTreeQueryUseCase · method · L43-L52 — public CurriculumTreeQueryUseCase( CurriculumSubjectRepository subjects, CurriculumLevelRepository levels, CurriculumTopicRepository topics, com.erg.ergspringboot.curriculum.internal.CurriculumReviewAccess reviewAccess)
- tree · method · L54-L97 — @Transactional(value = "postgresTransactionManager", readOnly = true) public CurriculumTreeResponse tree(String status, UserAccessContext access)
- subjectTree · method · L99-L113 — private CurriculumSubjectTree subjectTree( CurriculumSubject subject, List<CurriculumLevel> levelNodes, Map<String, List<CurriculumTopic>> topicsByLevel)
- nodeComparator · method · L115-L119 — private <T> Comparator<T> nodeComparator()
- sortOrder · method · L121-L132 — private Integer sortOrder(Object node)
- name · method · L134-L145 — private String name(Object node)
- assertTreeBound · method · L147-L154 — private void assertTreeBound(List<?> nodes, String type)
- normalizeStatus · method · L156-L171 — private String normalizeStatus(String status)
- tenantId · method · L173-L178 — private String tenantId(UserAccessContext access)
- blankToNull · method · L180-L182 — private String blankToNull(String value)
- toSubjectResponse · method · L184-L189 — private CurriculumSubjectResponse toSubjectResponse(CurriculumSubject subject)
- toLevelResponse · method · L191-L196 — private CurriculumLevelResponse toLevelResponse(CurriculumLevel level)
- toTopicResponse · method · L198-L203 — private CurriculumTopicResponse toTopicResponse(CurriculumTopic topic, String subjectId)
