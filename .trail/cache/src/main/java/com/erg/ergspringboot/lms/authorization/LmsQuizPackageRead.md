# src/main/java/com/erg/ergspringboot/lms/authorization/LmsQuizPackageRead.java

- LmsQuizPackageRead · interface · L4-L5 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.quiz.read', 'lms.quiz.play', '*')") public @interface LmsQuizPackageRead
