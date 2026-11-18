# src/main/java/com/erg/ergspringboot/crm/persistence/CrmSchoolDealRepository.java

- CrmSchoolDealRepository · interface · L12-L55 — public interface CrmSchoolDealRepository extends JpaRepository<CrmSchoolDeal, String>
- findByIdAndTenantId · method · L14-L14 — Optional<CrmSchoolDeal> findByIdAndTenantId(String id, String tenantId);
- findByTenantIdAndSchoolIdInOrderByCreatedAtDesc · method · L16-L16 — List<CrmSchoolDeal> findByTenantIdAndSchoolIdInOrderByCreatedAtDesc(String tenantId, Collection<String> schoolIds);
- findByTenantIdAndOwnerUserIdAndIdempotencyKey · method · L18-L19 — Optional<CrmSchoolDeal> findByTenantIdAndOwnerUserIdAndIdempotencyKey( String tenantId, String ownerUserId, String idempotencyKey);
- findByTenantIdAndOwnerUserIdAndStageIgnoreCaseOrderBySignedAtDesc · method · L21-L22 — List<CrmSchoolDeal> findByTenantIdAndOwnerUserIdAndStageIgnoreCaseOrderBySignedAtDesc( String tenantId, String ownerUserId, String stage);
- findByTenantIdAndOwnerUserIdOrderByCreatedAtDesc · method · L24-L24 — List<CrmSchoolDeal> findByTenantIdAndOwnerUserIdOrderByCreatedAtDesc(String tenantId, String ownerUserId);
- findByTenantIdAndOwnerUserIdAndCreatedAtBetween · method · L26-L27 — List<CrmSchoolDeal> findByTenantIdAndOwnerUserIdAndCreatedAtBetween( String tenantId, String ownerUserId, OffsetDateTime from, OffsetDateTime to);
- aggregatePerformance · method · L29-L46 — @Query(""" select count(deal.id) as totalCount, coalesce(sum(case when lower(deal.stage) = 'signed' then 1 else 0 end), 0) as signedCount, coalesce(sum(case when lower(deal.stage) = 'lost' then 1 else 0 end), 0) as lostCount, coalesce(sum(case when lower(deal.stage) = 'signed' then coalesce(deal.signedRevenue, 0) else 0 end), 0) as signedRevenue, coalesce(sum(case when lower(deal.stage) = 'signed' then 1 else 0 end), 0) as signedDealCount from CrmSchoolDeal deal where deal.tenantId = :tenantId and deal.ownerUserId = :ownerUserId and deal.createdAt between :from and :to """) DealPerformanceAggregate aggregatePerformance( @Param("tenantId") String tenantId, @Param("ownerUserId") String ownerUserId, @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to );
- DealPerformanceAggregate · interface · L48-L54 — interface DealPerformanceAggregate
- getTotalCount · method · L49-L49 — Long getTotalCount();
- getSignedCount · method · L50-L50 — Long getSignedCount();
- getLostCount · method · L51-L51 — Long getLostCount();
- getSignedRevenue · method · L52-L52 — java.math.BigDecimal getSignedRevenue();
- getSignedDealCount · method · L53-L53 — Long getSignedDealCount();
