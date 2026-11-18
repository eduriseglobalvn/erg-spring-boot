# src/main/java/com/erg/ergspringboot/controller/calendar/graphql/CalendarMutationGraphQlController.java

- CalendarMutationGraphQlController · class · L33-L179 — @Controller public class CalendarMutationGraphQlController
- CalendarMutationGraphQlController · method · L40-L49 — @Autowired public CalendarMutationGraphQlController( CalendarOperations calendar, GraphQlAccessSupport accessSupport, CalendarScopeService scopeService )
- CalendarMutationGraphQlController · method · L52-L56 — @Deprecated public CalendarMutationGraphQlController(CalendarCommandPort commands, GraphQlAccessSupport accessSupport, CalendarScopeService scopeService)
- previewTeachingSchedule · method · L58-L66 — @MutationMapping @CalendarCreate public CalendarPreviewPayload previewTeachingSchedule(@Argument CalendarBulkCreateRequest input)
- createTeachingSchedule · method · L68-L76 — @MutationMapping @CalendarCreate public CalendarBulkPayload createTeachingSchedule(@Argument CalendarBulkCreateRequest input)
- updateTeachingScheduleEvent · method · L78-L86 — @MutationMapping @CalendarUpdate public CalendarEventPayload updateTeachingScheduleEvent(@Argument CalendarEventUpdateRequest input)
- deleteTeachingScheduleEvent · method · L88-L96 — @MutationMapping @CalendarDelete public CalendarDeletePayload deleteTeachingScheduleEvent(@Argument CalendarEventDeleteRequest input)
- deleteTeacherSchedule · method · L98-L108 — @MutationMapping @CalendarDelete public CalendarDeletePayload deleteTeacherSchedule(@Argument DeleteTeacherScheduleRequest input)
- publishTeachingScheduleBatch · method · L110-L118 — @MutationMapping @CalendarPublish public CalendarBatchPayload publishTeachingScheduleBatch(@Argument String batchId)
- cancelTeachingScheduleBatch · method · L120-L128 — @MutationMapping @CalendarDelete public CalendarBatchPayload cancelTeachingScheduleBatch(@Argument String batchId)
- createRoom · method · L130-L138 — @MutationMapping @CalendarCreate public CalendarRoomOption createRoom(@Argument CreateRoomRequest input)
- importTeachingScheduleFromExcel · method · L153-L167 — @MutationMapping @CalendarImport public CalendarPreviewPayload importTeachingScheduleFromExcel( @Argument CalendarExcelImportRequest input)
- resolveUserId · method · L169-L171 — private String resolveUserId(ErgPrincipal principal)
- requireManagedSchool · method · L173-L178 — private void requireManagedSchool(ErgPrincipal principal, String schoolId)
