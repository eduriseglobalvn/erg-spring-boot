# src/test/java/com/erg/ergspringboot/calendar/internal/support/CalendarBulkInputNormalizerTest.java

- CalendarBulkInputNormalizerTest · class · L12-L89 — class CalendarBulkInputNormalizerTest
- trimsAndDeduplicatesIdentifiersOnce · method · L16-L29 — @Test void trimsAndDeduplicatesIdentifiersOnce()
- rejectsEmptyAndOversizedBulkRequests · method · L31-L42 — @Test void rejectsEmptyAndOversizedBulkRequests()
- rejectsRepeatWeeksOutsideSupportedRange · method · L44-L50 — @Test void rejectsRepeatWeeksOutsideSupportedRange()
- rejectsInvalidDateAndTooManyClassesPerRow · method · L52-L65 — @Test void rejectsInvalidDateAndTooManyClassesPerRow()
- rejectsOverlongNotesAndInvalidTimes · method · L67-L75 — @Test void rejectsOverlongNotesAndInvalidTimes()
- request · method · L77-L81 — private CalendarBulkCreateRequest request(List<CalendarBulkRowRequest> rows, int repeatWeeks, String resolveMode)
- row · method · L83-L88 — private CalendarBulkRowRequest row(List<String> classIds, List<String> mainTeachers, List<String> assistants)
