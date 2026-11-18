# src/main/java/com/erg/ergspringboot/content/lifecycle/authorization/ContentLifecycleTransition.java

- ContentLifecycleTransition · interface · L6-L8 — @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'content.manage', 'curriculum.manage', 'content.lifecycle.submit', 'content.lifecycle.approve', 'content.lifecycle.publish', 'content.lifecycle.archive', 'content.lifecycle.rollback', 'lms.quiz.publish')") public @interface ContentLifecycleTransition
