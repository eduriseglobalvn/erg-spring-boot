# src/main/java/com/erg/ergspringboot/calendar/internal/bulk/CalendarBulkReferenceDataUseCase.java

- CalendarBulkReferenceDataUseCase · class · L31-L151 — @Service public class CalendarBulkReferenceDataUseCase
- CalendarBulkReferenceDataUseCase · method · L43-L57 — @Autowired public CalendarBulkReferenceDataUseCase( ObjectProvider<ClassroomRepository> classrooms, ObjectProvider<SubjectRepository> subjects, ObjectProvider<LevelRepository> levels, ObjectProvider<UserRepository> users, ObjectProvider<CalendarRoomRepository> rooms, ObjectProvider<EducationUnitRepository> schools)
- CalendarBulkReferenceDataUseCase · method · L60-L73 — public CalendarBulkReferenceDataUseCase( ClassroomRepository classrooms, SubjectRepository subjects, LevelRepository levels, UserRepository users, CalendarRoomRepository rooms, EducationUnitRepository schools)
- load · method · L75-L135 — public ReferenceData load(String tenantId, String schoolId, CalendarBulkCreateRequest input)
- provider · method · L137-L144 — private static <T> ObjectProvider<T> provider(T value)
- {anonymous} · class · L138-L143 — new ObjectProvider<>()
- getObject · method · L139-L139 — @Override public T getObject(Object... args)
- getIfAvailable · method · L140-L140 — @Override public T getIfAvailable()
- getIfUnique · method · L141-L141 — @Override public T getIfUnique()
- getObject · method · L142-L142 — @Override public T getObject()
- require · method · L146-L150 — private static <T> T require(ObjectProvider<T> provider, String label)
