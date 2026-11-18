# src/main/java/com/erg/ergspringboot/calendar/internal/support/CalendarExcelImportService.java

- CalendarExcelImportService · class · L50-L166 — @Service @org.springframework.context.annotation.Profile("prototype") @Deprecated(since = "2026-08-08", forRemoval = false) public class CalendarExcelImportService
- parseImport · method · L73-L90 — public CalendarBulkCreateRequest parseImport( String tenantId, CalendarExcelImportRequest request, ReferenceData refData)
- validateFileExtension · method · L98-L108 — private void validateFileExtension(String fileName)
- validateRequiredColumns · method · L117-L125 — private void validateRequiredColumns(List<String> headerRow)
- convertRow · method · L131-L165 — private CalendarBulkRowRequest convertRow( String clientRowId, List<String> classIds, int weekday, String session, int periodStart, int periodCount, String startTime, String endTime, String subjectId, String levelId, String roomId, String roomName, List<String> mainTeacherIds, List<String> assistantTeacherIds, String note)
