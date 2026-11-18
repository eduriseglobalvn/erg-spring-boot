# src/main/java/com/erg/ergspringboot/calendar/authorization/CalendarPublish.java

- CalendarPublish · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.schedule.publish', 'lms.schedule.manage', 'lms.manage', '*')") public @interface CalendarPublish
