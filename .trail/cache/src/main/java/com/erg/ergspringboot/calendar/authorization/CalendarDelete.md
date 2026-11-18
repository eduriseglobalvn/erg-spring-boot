# src/main/java/com/erg/ergspringboot/calendar/authorization/CalendarDelete.java

- CalendarDelete · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.schedule.delete', 'lms.schedule.manage', 'lms.manage', '*')") public @interface CalendarDelete
