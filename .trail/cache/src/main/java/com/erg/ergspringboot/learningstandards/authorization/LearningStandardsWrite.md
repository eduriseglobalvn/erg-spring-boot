# src/main/java/com/erg/ergspringboot/learningstandards/authorization/LearningStandardsWrite.java

- LearningStandardsWrite · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'learning.standards.manage', '*')") public @interface LearningStandardsWrite
