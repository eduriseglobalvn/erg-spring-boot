# src/main/java/com/erg/ergspringboot/calendar/authorization/CalendarRead.java

- CalendarRead · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.schedule.read', 'lms.schedule.manage', 'lms.manage', '*')") public @interface CalendarRead
