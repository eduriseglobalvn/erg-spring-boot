# src/test/java/com/erg/ergspringboot/lcms/internal/readmodel/QuestionBankWorkspaceQueryCountIntegrationTest.java

- QuestionBankWorkspaceQueryCountIntegrationTest · class · L34-L306 — @ActiveProfiles("test") @SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true") @Transactional @EnabledIf("postgresProofDatabaseAvailable") class QuestionBankWorkspaceQueryCountIntegrationTest
- registerPostgres · method · L40-L43 — @DynamicPropertySource static void registerPostgres(DynamicPropertyRegistry registry)
- questionBankWorkspaceKeepsQueryCountBoundedAcrossQuestionsOptionsQuizzesAndUsage · method · L55-L112 — @Test void questionBankWorkspaceKeepsQueryCountBoundedAcrossQuestionsOptionsQuizzesAndUsage()
- seedQuestionBank · method · L114-L177 — private void seedQuestionBank(String tenantId, int questionCount, int quizCount)
- explainUsageQuery · method · L179-L209 — private List<String> explainUsageQuery(String tenantId, List<String> questionIds)
- isPostgreSql · method · L211-L215 — private boolean isPostgreSql()
- postgresProofDatabaseAvailable · method · L217-L229 — static boolean postgresProofDatabaseAvailable()
- firstText · method · L231-L238 — private static String firstText(String... values)
- taxonomy · method · L240-L252 — private TaxonomyRef taxonomy( String tenantId, String slug, String subjectName, String levelName, String topicName, int order )
- questionId · method · L254-L256 — private String questionId(int index)
- quizId · method · L258-L260 — private String quizId(int index)
- wrapQuestionIndex · method · L262-L264 — private int wrapQuestionIndex(int index, int questionCount)
- subject · method · L266-L276 — private CurriculumSubject subject(String id, String tenantId, String name, String code)
- level · method · L278-L289 — private CurriculumLevel level(String id, String tenantId, String subjectId, String name, int order)
- topic · method · L291-L302 — private CurriculumTopic topic(String id, String tenantId, String levelId, String name, int order)
- TaxonomyRef · struct · L304-L305 — private record TaxonomyRef(CurriculumSubject subject, CurriculumLevel level, CurriculumTopic topic)
