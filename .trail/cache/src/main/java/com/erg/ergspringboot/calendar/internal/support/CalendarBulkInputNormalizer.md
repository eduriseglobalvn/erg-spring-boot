# src/main/java/com/erg/ergspringboot/calendar/internal/support/CalendarBulkInputNormalizer.java

- CalendarBulkInputNormalizer · class · L13-L115 — @Component public class CalendarBulkInputNormalizer
- normalize · method · L23-L43 — public CalendarBulkCreateRequest normalize(CalendarBulkCreateRequest input)
- normalizeRow · method · L45-L62 — private CalendarBulkRowRequest normalizeRow(CalendarBulkRowRequest row)
- normalizeIds · method · L64-L72 — private static List<String> normalizeIds(List<String> values)
- requireMax · method · L74-L76 — private static void requireMax(List<String> values, int max, String field)
- requireLength · method · L78-L82 — private static void requireLength(String value, int max, String field)
- parseDate · method · L84-L90 — private static void parseDate(String value, String field)
- parseTime · method · L92-L99 — private static String parseTime(String value, String field)
- requireText · method · L101-L105 — private static String requireText(String value, String field)
- upper · method · L107-L110 — private static String upper(String value)
- trimToNull · method · L112-L114 — private static String trimToNull(String value)
