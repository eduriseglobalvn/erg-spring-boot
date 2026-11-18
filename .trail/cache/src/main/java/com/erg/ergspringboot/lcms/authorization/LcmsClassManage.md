# src/main/java/com/erg/ergspringboot/lcms/authorization/LcmsClassManage.java

- LcmsClassManage · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.class.manage', '*')") public @interface LcmsClassManage
