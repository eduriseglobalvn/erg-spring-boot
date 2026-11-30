package com.erg.ergspringboot.ams.web;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.security.AuthenticatedTenant;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;

/** Shared controller plumbing: the verified principal and the response envelope. */
final class AmsWeb {

    private AmsWeb() {}

    static ErgPrincipal principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof ErgPrincipal principal)) {
            throw new ForbiddenException("Authentication is required.");
        }
        AuthenticatedTenant.require(principal.tenantId());
        return principal;
    }

    static <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request) {
        return ApiResponse.success(200, message, data, request.getRequestURI(), RequestCorrelation.current(request));
    }

    static byte[] bytes(MultipartFile file) {
        if (file == null || file.isEmpty()) throw AmsException.invalid("Thiếu tệp");
        try {
            return file.getBytes();
        } catch (IOException unreadable) {
            throw new AmsException(HttpStatus.BAD_REQUEST, "AMS_INVALID_VALUE", "Tệp không đọc được");
        }
    }
}
