# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsQuizWorkspaceRead.java

- LcmsQuizWorkspaceRead · interface · L4-L6 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.exercise.read', 'lms.quiz.read', 'lms.exercise.create', 'lms.quiz.create', 'lms.manage', '*')") public @interface LcmsQuizWorkspaceRead
