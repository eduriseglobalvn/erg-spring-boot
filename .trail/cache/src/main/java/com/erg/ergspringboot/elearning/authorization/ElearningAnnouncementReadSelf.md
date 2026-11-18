# src/main/java/com/erg/ergspringboot/elearning/authorization/ElearningAnnouncementReadSelf.java

- ElearningAnnouncementReadSelf · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'elearning.announcement.read_self', '*')") public @interface ElearningAnnouncementReadSelf
