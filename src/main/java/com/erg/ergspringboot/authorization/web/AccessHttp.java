package com.erg.ergspringboot.authorization.web;

import com.erg.ergspringboot.authorization.internal.access.AccessCaller;
import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** The envelope and the caller, the same for every access-console controller. */
final class AccessHttp {

    private AccessHttp() {
    }

    static AccessCaller caller(HttpServletRequest request) {
        return AccessCaller.current(RequestCorrelation.current(request), request.getRemoteAddr(), request.getHeader("User-Agent"));
    }

    static int page(int page) {
        return Math.max(page, 0);
    }

    static int size(int size) {
        return Math.clamp(size, 1, 100);
    }

    /** At most a hundred years, so a silly number stays a valid date. */
    static Integer days(Integer days) {
        return days == null ? null : Integer.valueOf(Math.clamp(days, 0, 36500));
    }

    static <T> ApiResponse<T> ok(T data, HttpServletRequest request) {
        return ApiResponse.success(200, "Success", data, request.getRequestURI(), RequestCorrelation.current(request));
    }

    static <T> ResponseEntity<ApiResponse<T>> created(T data, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(201, "Created", data,
                request.getRequestURI(), RequestCorrelation.current(request)));
    }
}
