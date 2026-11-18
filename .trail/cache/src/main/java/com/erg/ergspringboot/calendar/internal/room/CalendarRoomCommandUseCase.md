# src/main/java/com/erg/ergspringboot/calendar/internal/room/CalendarRoomCommandUseCase.java

- CalendarRoomCommandUseCase · class · L13-L65 — @Service public class CalendarRoomCommandUseCase
- CalendarRoomCommandUseCase · method · L21-L24 — public CalendarRoomCommandUseCase(CalendarRoomRepository rooms)
- CalendarRoomCommandUseCase · method · L26-L30 — @Autowired public CalendarRoomCommandUseCase(ObjectProvider<CalendarRoomRepository> roomProvider)
- create · method · L32-L55 — @Transactional("postgresTransactionManager") public CalendarRoomOption create( String tenantId, String schoolId, String roomName, String actorId)
- repository · method · L57-L64 — private CalendarRoomRepository repository()
