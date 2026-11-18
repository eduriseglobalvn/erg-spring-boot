# src/main/java/com/erg/ergspringboot/lms/persistence/SubjectRepository.java

- SubjectRepository · interface · L10-L44 — public interface SubjectRepository extends JpaRepository<Subject, String>
- findByTenantIdAndStatusIgnoreCaseOrderByNameAsc · method · L12-L12 — List<Subject> findByTenantIdAndStatusIgnoreCaseOrderByNameAsc(String tenantId, String status);
- findByTenantIdAndCodeIgnoreCase · method · L14-L14 — java.util.Optional<Subject> findByTenantIdAndCodeIgnoreCase(String tenantId, String code);
- findTop500ByTenantIdAndStatusIgnoreCaseOrderByNameAsc · method · L16-L16 — List<Subject> findTop500ByTenantIdAndStatusIgnoreCaseOrderByNameAsc(String tenantId, String status);
- findByTenantIdAndStatusIgnoreCaseOrderByNameAsc · method · L18-L19 — List<Subject> findByTenantIdAndStatusIgnoreCaseOrderByNameAsc( String tenantId, String status, Pageable pageable);
- findQuestionBankSubjectOptions · method · L21-L31 — @Query(""" select new com.erg.ergspringboot.curriculum.persistence.projection.QuestionBankOptionProjection(s.id, s.name, null, null, s.code) from Subject s where s.tenantId = :tenantId and (:status is null or lower(s.status) = lower(:status)) order by lower(s.name) asc, s.id asc """) List<QuestionBankOptionProjection> findQuestionBankSubjectOptions( @Param("tenantId") String tenantId, @Param("status") String status );
- findSchoolSubjects · method · L33-L43 — @Query(value = """ select * from lms_subjects where tenant_id = :tenantId and scope ->> 'schoolId' = :schoolId and lower(coalesce(status, '')) <> 'archived' order by name asc """, nativeQuery = true) List<Subject> findSchoolSubjects( @Param("tenantId") String tenantId, @Param("schoolId") String schoolId, Pageable pageable);
