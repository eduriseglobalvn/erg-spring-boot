# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsQuizUpdate.java

- LcmsQuizUpdate · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.exercise.update', 'lms.quiz.create', '*')") public @interface LcmsQuizUpdate
