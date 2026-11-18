# src/main/java/com/erg/ergspringboot/calendar/authorization/CalendarCreate.java

- CalendarCreate · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.schedule.create', 'lms.schedule.manage', 'lms.manage', '*')") public @interface CalendarCreate
