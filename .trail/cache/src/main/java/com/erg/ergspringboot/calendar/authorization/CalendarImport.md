# src/main/java/com/erg/ergspringboot/calendar/authorization/CalendarImport.java

- CalendarImport · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.schedule.import', 'lms.schedule.manage', 'lms.manage', '*')") public @interface CalendarImport
