# src/main/java/com/erg/ergspringboot/learningoutcomes/authorization/LearningOutcomesIssueCertificate.java

- LearningOutcomesIssueCertificate · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'learning.outcomes.issue_certificate', 'learning.outcomes.manage', '*')") public @interface LearningOutcomesIssueCertificate
