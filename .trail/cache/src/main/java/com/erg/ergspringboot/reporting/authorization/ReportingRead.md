# src/main/java/com/erg/ergspringboot/reporting/authorization/ReportingRead.java

- ReportingRead · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.report.read', 'lms.grade.read', 'lms.manage', '*')") public @interface ReportingRead
