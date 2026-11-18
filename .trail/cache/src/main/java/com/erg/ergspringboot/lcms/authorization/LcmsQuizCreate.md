# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsQuizCreate.java

- LcmsQuizCreate · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.exercise.create', 'lms.quiz.create', '*')") public @interface LcmsQuizCreate
