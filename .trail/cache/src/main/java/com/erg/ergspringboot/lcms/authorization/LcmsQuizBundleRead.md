# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsQuizBundleRead.java

- LcmsQuizBundleRead · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.quiz.read', '*')") public @interface LcmsQuizBundleRead
