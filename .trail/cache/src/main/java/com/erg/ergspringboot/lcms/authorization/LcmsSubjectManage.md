# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsSubjectManage.java

- LcmsSubjectManage · interface · L10-L14 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.subject.manage', 'curriculum.manage', 'lms.class.manage', '*')") public @interface LcmsSubjectManage
