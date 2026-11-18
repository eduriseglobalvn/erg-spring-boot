# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsReportRead.java

- LcmsReportRead · interface · L4-L6 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.report.read', 'lms.grade.read', 'lms.manage', '*')") public @interface LcmsReportRead
