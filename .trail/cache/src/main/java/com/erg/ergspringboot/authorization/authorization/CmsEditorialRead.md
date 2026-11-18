# src/main/java/com/erg/ergspringboot/authorization/authorization/CmsEditorialRead.java

- CmsEditorialRead · interface · L7-L9 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'cms.posts.update', 'cms.posts.delete', '*')") public @interface CmsEditorialRead
