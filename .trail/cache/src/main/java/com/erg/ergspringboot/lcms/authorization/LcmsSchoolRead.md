# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsSchoolRead.java

- LcmsSchoolRead · interface · L4-L6 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.school.read', 'lms.school.update', 'lms.manage', '*')") public @interface LcmsSchoolRead
