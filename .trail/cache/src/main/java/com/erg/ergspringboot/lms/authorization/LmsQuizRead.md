# src/main/java/com/erg/ergspringboot/lms/authorization/LmsQuizRead.java

- LmsQuizRead · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.quiz.read', '*')") public @interface LmsQuizRead
