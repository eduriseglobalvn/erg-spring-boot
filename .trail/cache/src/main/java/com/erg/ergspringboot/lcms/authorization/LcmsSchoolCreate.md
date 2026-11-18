# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsSchoolCreate.java

- LcmsSchoolCreate · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.school.create', '*')") public @interface LcmsSchoolCreate
