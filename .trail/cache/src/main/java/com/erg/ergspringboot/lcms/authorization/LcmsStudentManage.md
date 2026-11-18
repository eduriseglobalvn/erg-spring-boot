# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsStudentManage.java

- LcmsStudentManage · interface · L10-L14 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.student.manage', 'lms.class.manage', '*')") public @interface LcmsStudentManage
