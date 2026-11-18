# src/main/java/com/erg/ergspringboot/calendar/internal/readmodel/CalendarFullCatalogQueryUseCase.java

- CalendarFullCatalogQueryUseCase · class · L38-L214 — public final class CalendarFullCatalogQueryUseCase
- CalendarFullCatalogQueryUseCase · method · L52-L67 — public CalendarFullCatalogQueryUseCase( CalendarEventTeacherRepository eventTeacherRepository, ClassroomRepository classroomRepository, SubjectRepository subjectRepository, LevelRepository levelRepository, EducationUnitRepository educationUnitRepository, CalendarRoomRepository roomRepository, UserDirectoryPort userDirectory)
- catalog · method · L69-L152 — public CalendarCatalogResponse catalog( String tenantId, List<String> schoolIds, OffsetDateTime from, OffsetDateTime to)
- findTeachers · method · L154-L163 — private List<UserAccountProjection> findTeachers(String tenantId, List<String> schoolIds)
- findHomeroomTeacherIds · method · L165-L174 — private List<String> findHomeroomTeacherIds(String tenantId, List<String> schoolIds)
- findTeacherColorKeys · method · L176-L192 — private Map<String, String> findTeacherColorKeys( String tenantId, List<String> schoolIds, OffsetDateTime from, OffsetDateTime to)
- sortUsers · method · L194-L202 — private List<UserAccountProjection> sortUsers(List<UserAccountProjection> users)
- requireBound · method · L204-L209 — private void requireBound(Collection<?> options, String section)
- nonNull · method · L211-L213 — private <T> List<T> nonNull(List<T> primary, Supplier<List<T>> fallback)
