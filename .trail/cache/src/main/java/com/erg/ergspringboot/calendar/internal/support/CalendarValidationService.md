# src/main/java/com/erg/ergspringboot/calendar/internal/support/CalendarValidationService.java

- CalendarValidationService · class · L16-L139 — @Service public class CalendarValidationService
- validateRows · method · L19-L127 — public List<RowValidationResult> validateRows( CalendarBulkCreateRequest input, CalendarExpansionService.ReferenceData refData )
- msg · method · L129-L131 — private static CalendarRowMessageResponse msg(String code, String field, String message)
- RowValidationResult · struct · L133-L138 — public record RowValidationResult( String clientRowId, boolean valid, List<CalendarRowMessageResponse> errors, List<CalendarRowMessageResponse> warnings )
