# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsSchoolArchive.java

- LcmsSchoolArchive · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.school.archive', '*')") public @interface LcmsSchoolArchive
