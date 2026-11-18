# src/main/java/com/erg/ergspringboot/crm/persistence/CrmSchoolContactRepository.java

- CrmSchoolContactRepository · interface · L8-L12 — public interface CrmSchoolContactRepository extends JpaRepository<CrmSchoolContact, String>
- findByTenantIdAndSchoolIdInOrderByIsPrimaryDescCreatedAtAsc · method · L10-L11 — List<CrmSchoolContact> findByTenantIdAndSchoolIdInOrderByIsPrimaryDescCreatedAtAsc( String tenantId, Collection<String> schoolIds);
