# src/main/java/com/erg/ergspringboot/curriculum/persistence/CurriculumProgramRowRepository.java

- CurriculumProgramRowRepository · interface · L10-L16 — public interface CurriculumProgramRowRepository extends JpaRepository<CurriculumProgramRow, String>
- findByTenantIdAndProgramIdOrderBySortOrderAscPeriodAsc · method · L11-L11 — List<CurriculumProgramRow> findByTenantIdAndProgramIdOrderBySortOrderAscPeriodAsc(String tenantId, String programId);
- deleteByTenantIdAndProgramId · method · L13-L15 — @Modifying(clearAutomatically = true, flushAutomatically = true) @Query("DELETE FROM CurriculumProgramRow r WHERE r.tenantId = :tenantId AND r.programId = :programId") void deleteByTenantIdAndProgramId(@Param("tenantId") String tenantId, @Param("programId") String programId);
