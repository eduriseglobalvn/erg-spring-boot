# src/main/java/com/erg/ergspringboot/lms/persistence/TopicRepository.java

- TopicRepository · interface · L9-L26 — public interface TopicRepository extends JpaRepository<Topic, String>
- findByTenantIdAndLevelIdAndStatusIgnoreCaseOrderByOrderAscNameAsc · method · L11-L11 — List<Topic> findByTenantIdAndLevelIdAndStatusIgnoreCaseOrderByOrderAscNameAsc(String tenantId, String levelId, String status);
- findQuestionBankTopicOptions · method · L13-L25 — @Query(""" select new com.erg.ergspringboot.curriculum.persistence.projection.QuestionBankOptionProjection(t.id, t.name, null, t.levelId, t.code) from Topic t where t.tenantId = :tenantId and (:levelId is null or t.levelId = :levelId) and (:status is null or lower(t.status) = lower(:status)) order by t.order asc nulls last, lower(t.name) asc, t.id asc """) List<QuestionBankOptionProjection> findQuestionBankTopicOptions( @Param("tenantId") String tenantId, @Param("levelId") String levelId, @Param("status") String status );
