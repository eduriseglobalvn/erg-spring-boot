# src/main/java/com/erg/ergspringboot/learningstandards/authorization/LearningStandardsRead.java

- LearningStandardsRead · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'learning.standards.read', 'learning.standards.manage', '*')") public @interface LearningStandardsRead
