package com.erg.ergspringboot.ams.authorization;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Opens the write to whoever may close periods; {@code AdminService} also asks for the export right, because an
 * {@code .export} name is a read right and must never open a write route by itself.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'ams.depreciation.close', 'ams.finance', 'ams.admin', '*')")
public @interface AmsSheetManage {
}
