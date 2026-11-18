# src/main/java/com/erg/ergspringboot/calendar/internal/support/CalendarDataLoaderRegistry.java

- CalendarDataLoaderRegistry · class · L27-L111 — @Configuration public class CalendarDataLoaderRegistry
- CalendarDataLoaderRegistry · method · L35-L40 — public CalendarDataLoaderRegistry( CalendarEventTeacherRepository eventTeacherRepository, CalendarEventRepository eventRepository)
- calendarEventTeacherByEventIdLoader · method · L50-L75 — @Bean public DataLoader<String, List<CalendarEventTeacher>> calendarEventTeacherByEventIdLoader()
- calendarEventByBatchIdLoader · method · L85-L110 — @Bean public DataLoader<String, List<CalendarEvent>> calendarEventByBatchIdLoader()
