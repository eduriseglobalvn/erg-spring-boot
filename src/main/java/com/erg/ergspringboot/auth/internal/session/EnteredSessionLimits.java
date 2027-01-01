package com.erg.ergspringboot.auth.internal.session;

import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.security.EnteredSession;
import com.erg.ergspringboot.platform.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * What an administrator inside someone else's account may not do: take the account over. The password, the recovery
 * email and the account's other sessions stay the owner's, and the desktop app is not signed in from here.
 */
@Component
public class EnteredSessionLimits implements HandlerInterceptor, WebMvcConfigurer {

    static final String MESSAGE = "Đang vào hộ tài khoản nên không đổi được mật khẩu, email khôi phục hay phiên đăng nhập của người này";
    private static final Set<String> OWNERS_ALONE = Set.of(
            "/api/v1/users/me/password", "/api/v1/users/me/recovery-email", "/api/v1/users/me/sessions", "/api/v1/auth/logout-all",
            "/api/v1/auth/logout-others", "/api/v1/auth/app-code");

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("GET".equals(request.getMethod()) || EnteredSession.by(SecurityUtils.principal()) == null) return true;
        Object matched = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String path = matched instanceof String text ? text : request.getRequestURI();
        if (OWNERS_ALONE.stream().anyMatch(path::startsWith) || path.matches("/api/v1/sessions?/.*")) {
            throw new ForbiddenException(MESSAGE);
        }
        return true;
    }
}
