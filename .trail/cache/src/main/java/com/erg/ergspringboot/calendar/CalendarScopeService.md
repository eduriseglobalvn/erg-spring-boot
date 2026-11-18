# src/main/java/com/erg/ergspringboot/calendar/CalendarScopeService.java

- CalendarScopeService · class · L22-L92 — @Service public class CalendarScopeService
- CalendarScopeService · method · L29-L36 — public CalendarScopeService( GraphQlAccessSupport accessSupport, CalendarEventRepository eventRepository, CalendarBatchRepository batchRepository)
- requireManagedSchools · method · L46-L59 — public List<String> requireManagedSchools(ErgPrincipal principal, List<String> requested)
- requireEvent · method · L65-L70 — public CalendarEvent requireEvent(ErgPrincipal principal, String tenantId, String eventId)
- requireBatch · method · L76-L81 — public CalendarBatch requireBatch(ErgPrincipal principal, String tenantId, String batchId)
- normalize · method · L83-L91 — private List<String> normalize(List<String> values)
