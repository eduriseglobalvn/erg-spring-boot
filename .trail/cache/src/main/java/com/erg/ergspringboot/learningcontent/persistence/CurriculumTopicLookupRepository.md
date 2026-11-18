# src/main/java/com/erg/ergspringboot/learningcontent/persistence/CurriculumTopicLookupRepository.java

- CurriculumTopicLookupRepository · interface · L6-L21 — public interface CurriculumTopicLookupRepository extends Repository<com.erg.ergspringboot.learningcontent.persistence.TopicContentItem, String>
- existsActiveTopicInTenant · method · L8-L20 — @Query( value = """ select exists ( select 1 from curriculum_topics topic where topic.id = :topicId and topic.tenant_id = :tenantId and lower(coalesce(topic.status, 'active')) <> 'archived' ) """, nativeQuery = true ) boolean existsActiveTopicInTenant(String topicId, String tenantId);
