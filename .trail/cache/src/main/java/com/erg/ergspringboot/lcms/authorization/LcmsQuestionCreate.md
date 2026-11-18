# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsQuestionCreate.java

- LcmsQuestionCreate · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.exercise.create', 'lms.quiz.create', '*')") public @interface LcmsQuestionCreate
