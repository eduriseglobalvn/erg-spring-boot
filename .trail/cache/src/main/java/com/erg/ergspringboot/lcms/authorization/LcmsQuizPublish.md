# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsQuizPublish.java

- LcmsQuizPublish · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.quiz.publish', '*')") public @interface LcmsQuizPublish
