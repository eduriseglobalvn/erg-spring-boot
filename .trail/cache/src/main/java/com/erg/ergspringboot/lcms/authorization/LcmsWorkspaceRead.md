# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsWorkspaceRead.java

- LcmsWorkspaceRead · interface · L4-L6 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.exercise.read', 'lms.quiz.read', 'content.manage', '*')") public @interface LcmsWorkspaceRead
