# src/main/java/com/erg/ergspringboot/learningstandards/authorization/LearningStandardsLaunch.java

- LearningStandardsLaunch · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'learning.standards.launch', 'learning.standards.manage', '*')") public @interface LearningStandardsLaunch
