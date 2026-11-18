# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsQuestionDelete.java

- LcmsQuestionDelete · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.exercise.delete', 'lms.quiz.create', '*')") public @interface LcmsQuestionDelete
