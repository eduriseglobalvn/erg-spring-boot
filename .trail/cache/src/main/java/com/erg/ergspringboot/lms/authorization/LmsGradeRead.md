# src/main/java/com/erg/ergspringboot/lms/authorization/LmsGradeRead.java

- LmsGradeRead · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.grade.read', '*')") public @interface LmsGradeRead
