# src/main/java/com/erg/ergspringboot/learningoutcomes/authorization/LearningOutcomesWrite.java

- LearningOutcomesWrite · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'learning.outcomes.manage', '*')") public @interface LearningOutcomesWrite
