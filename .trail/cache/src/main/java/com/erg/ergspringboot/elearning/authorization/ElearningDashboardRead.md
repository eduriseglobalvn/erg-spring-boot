# src/main/java/com/erg/ergspringboot/elearning/authorization/ElearningDashboardRead.java

- ElearningDashboardRead · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'elearning.dashboard.read', '*')") public @interface ElearningDashboardRead
