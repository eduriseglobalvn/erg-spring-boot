# src/main/java/com/erg/ergspringboot/controller/calendar/graphql/CalendarLcmsQueryGraphQlController.java

- CalendarLcmsQueryGraphQlController · class · L21-L104 — @Controller public class CalendarLcmsQueryGraphQlController
- CalendarLcmsQueryGraphQlController · method · L28-L37 — @org.springframework.beans.factory.annotation.Autowired public CalendarLcmsQueryGraphQlController( CalendarOperations calendar, GraphQlAccessSupport accessSupport, CalendarScopeService scopeService )
- CalendarLcmsQueryGraphQlController · method · L40-L44 — @Deprecated public CalendarLcmsQueryGraphQlController(CalendarReadPort reads, GraphQlAccessSupport accessSupport, CalendarScopeService scopeService)
- teachingCalendarWorkspace · method · L46-L60 — @SchemaMapping(typeName = "LcmsQuery", field = "teachingCalendarWorkspace") @CalendarRead public CalendarWorkspaceResponse teachingCalendarWorkspace(@Argument CalendarWorkspaceRequest input)
- teachingScheduleBatches · method · L62-L74 — @SchemaMapping(typeName = "LcmsQuery", field = "teachingScheduleBatches") @CalendarRead public CalendarBatchPageResponse teachingScheduleBatches(@Argument TeachingScheduleBatchListRequest input)
- teachingScheduleBatch · method · L76-L87 — @SchemaMapping(typeName = "LcmsQuery", field = "teachingScheduleBatch") @CalendarRead public CalendarBatchDetailResponse teachingScheduleBatch(@Argument TeachingScheduleBatchDetailRequest input)
- resolveScopedSchoolFilter · method · L89-L103 — private String resolveScopedSchoolFilter(ErgPrincipal principal, String requestedSchoolId)
