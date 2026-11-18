# src/main/java/com/erg/ergspringboot/elearning/authorization/ElearningDiscussionWriteSelf.java

- ElearningDiscussionWriteSelf · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'elearning.discussion.write_self', '*')") public @interface ElearningDiscussionWriteSelf
