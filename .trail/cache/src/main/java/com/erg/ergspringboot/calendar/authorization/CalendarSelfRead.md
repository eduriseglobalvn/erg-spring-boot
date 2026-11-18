# src/main/java/com/erg/ergspringboot/calendar/authorization/CalendarSelfRead.java

- CalendarSelfRead · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.schedule.read_self', 'lms.schedule.read', 'lms.schedule.manage', 'lms.manage', '*')") public @interface CalendarSelfRead
