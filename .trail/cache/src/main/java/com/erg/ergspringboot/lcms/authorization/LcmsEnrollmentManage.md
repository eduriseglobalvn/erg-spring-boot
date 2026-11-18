# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsEnrollmentManage.java

- LcmsEnrollmentManage · interface · L10-L14 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.enrollment.manage', 'lms.class.manage', '*')") public @interface LcmsEnrollmentManage
