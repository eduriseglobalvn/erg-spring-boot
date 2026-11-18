# src/main/java/com/erg/ergspringboot/curriculum/internal/impact/CurriculumImpactQueryUseCase.java

- CurriculumImpactQueryUseCase · class · L22-L177 — @Service @Transactional(value = "postgresTransactionManager", readOnly = true) public class CurriculumImpactQueryUseCase
- CurriculumImpactQueryUseCase · method · L33-L46 — public CurriculumImpactQueryUseCase( CurriculumSubjectRepository subjects, CurriculumLevelRepository levels, CurriculumTopicRepository topics, List<CurriculumUsageCounter> usageCounters)
- subjectImpact · method · L48-L64 — public CurriculumImpactResponse subjectImpact(String id, UserAccessContext access)
- levelImpact · method · L66-L82 — public CurriculumImpactResponse levelImpact(String id, UserAccessContext access)
- topicImpact · method · L84-L98 — public CurriculumImpactResponse topicImpact(String id, UserAccessContext access)
- impact · method · L100-L127 — private CurriculumImpactResponse impact( String id, String nodeType, String status, CurriculumImpactCounts counts)
- topicIdsForSubject · method · L129-L133 — private List<String> topicIdsForSubject(String tenantId, String subjectId)
- topicIdsForLevel · method · L135-L137 — private List<String> topicIdsForLevel(String tenantId, String levelId)
- topicIdsForLevels · method · L139-L145 — private List<String> topicIdsForLevels(String tenantId, List<String> levelIds)
- usage · method · L147-L153 — private Usage usage(String tenantId, Node node, String id, List<String> topicIds)
- requireSubject · method · L155-L158 — private CurriculumSubject requireSubject(String id, String tenantId)
- requireLevel · method · L160-L163 — private CurriculumLevel requireLevel(String id, String tenantId)
- requireTopic · method · L165-L168 — private CurriculumTopic requireTopic(String id, String tenantId)
- tenantId · method · L170-L172 — private String tenantId(UserAccessContext access)
- blankToNull · method · L174-L176 — private String blankToNull(String value)
