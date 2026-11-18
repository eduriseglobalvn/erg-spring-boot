# src/main/java/com/erg/ergspringboot/learningoutcomes/authorization/LearningOutcomesRead.java

- LearningOutcomesRead · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'learning.outcomes.read', 'learning.outcomes.manage', '*')") public @interface LearningOutcomesRead
