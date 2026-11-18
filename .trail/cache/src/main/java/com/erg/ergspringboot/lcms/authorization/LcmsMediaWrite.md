# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsMediaWrite.java

- LcmsMediaWrite · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.quiz.create', '*')") public @interface LcmsMediaWrite
