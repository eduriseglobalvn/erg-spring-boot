# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsSchoolUpdate.java

- LcmsSchoolUpdate · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.school.update', 'lms.class.manage', '*')") public @interface LcmsSchoolUpdate
