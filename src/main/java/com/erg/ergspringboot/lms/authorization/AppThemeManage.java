package com.erg.ergspringboot.lms.authorization;
import java.lang.annotation.*; import org.springframework.security.access.prepost.PreAuthorize;
/** Holiday looks of the desktop app are global (every tenant sees them), so only platform operators edit them. */
@Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'operations.manage', '*')") public @interface AppThemeManage { }
