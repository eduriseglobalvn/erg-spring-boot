# src/main/java/com/erg/ergspringboot/calendar/internal/bulk/CalendarBulkPreviewUseCase.java

- CalendarBulkPreviewUseCase · class · L30-L141 — @Service public class CalendarBulkPreviewUseCase
- CalendarBulkPreviewUseCase · method · L39-L51 — @Autowired public CalendarBulkPreviewUseCase( ObjectProvider<CalendarBulkInputNormalizer> normalizers, ObjectProvider<CalendarBulkReferenceDataUseCase> referenceData, ObjectProvider<CalendarValidationService> validators, ObjectProvider<CalendarExpansionService> expansions, ObjectProvider<CalendarConflictService> conflicts)
- CalendarBulkPreviewUseCase · method · L54-L65 — public CalendarBulkPreviewUseCase( CalendarBulkInputNormalizer normalizer, CalendarBulkReferenceDataUseCase referenceData, CalendarValidationService validator, CalendarExpansionService expansion, CalendarConflictService conflict)
- preview · method · L67-L125 — @Transactional("postgresTransactionManager") public CalendarPreviewPayload preview( String tenantId, CalendarBulkCreateRequest input, String userId)
- provider · method · L127-L134 — private static <T> ObjectProvider<T> provider(T value)
- {anonymous} · class · L128-L133 — new ObjectProvider<>()
- getObject · method · L129-L129 — @Override public T getObject(Object... args)
- getIfAvailable · method · L130-L130 — @Override public T getIfAvailable()
- getIfUnique · method · L131-L131 — @Override public T getIfUnique()
- getObject · method · L132-L132 — @Override public T getObject()
- require · method · L136-L140 — private static <T> T require(ObjectProvider<T> provider, String label)
