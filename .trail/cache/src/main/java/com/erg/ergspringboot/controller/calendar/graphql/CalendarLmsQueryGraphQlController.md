# src/main/java/com/erg/ergspringboot/controller/calendar/graphql/CalendarLmsQueryGraphQlController.java

- CalendarLmsQueryGraphQlController · class · L17-L87 — @Controller public class CalendarLmsQueryGraphQlController
- CalendarLmsQueryGraphQlController · method · L23-L30 — @org.springframework.beans.factory.annotation.Autowired public CalendarLmsQueryGraphQlController( CalendarOperations calendar, GraphQlAccessSupport accessSupport )
- CalendarLmsQueryGraphQlController · method · L33-L37 — @Deprecated public CalendarLmsQueryGraphQlController(CalendarReadPort reads, GraphQlAccessSupport accessSupport)
- myTeachingCalendar · method · L39-L58 — @SchemaMapping(typeName = "LmsQuery", field = "myTeachingCalendar") @CalendarSelfRead public CalendarWorkspaceResponse myTeachingCalendar(@Argument MyCalendarRequest input)
- myStudentCalendar · method · L60-L78 — @SchemaMapping(typeName = "LmsQuery", field = "myStudentCalendar") @CalendarSelfRead public CalendarWorkspaceResponse myStudentCalendar(@Argument MyStudentCalendarInput input)
- requirePrincipalUserId · method · L80-L86 — private String requirePrincipalUserId(ErgPrincipal principal)
