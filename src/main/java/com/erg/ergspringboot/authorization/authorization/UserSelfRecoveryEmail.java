package com.erg.ergspringboot.authorization.authorization;

import java.lang.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;

@Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'account.self.recovery_email.update', '*')")
public @interface UserSelfRecoveryEmail { }
