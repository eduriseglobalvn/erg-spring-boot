# src/main/java/com/erg/ergspringboot/calendar/authorization/CalendarUpdate.java

- CalendarUpdate · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.schedule.update', 'lms.schedule.manage', 'lms.manage', '*')") public @interface CalendarUpdate
