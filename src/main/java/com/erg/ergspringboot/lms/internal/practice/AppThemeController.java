package com.erg.ergspringboot.lms.internal.practice;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.lms.authorization.AppThemeManage;
import com.erg.ergspringboot.lms.internal.practice.AppThemeDtos.AppThemeDetail;
import com.erg.ergspringboot.lms.internal.practice.AppThemeDtos.CurrentAppTheme;
import com.erg.ergspringboot.lms.internal.practice.AppThemeDtos.AppThemeRequest;
import com.erg.ergspringboot.platform.security.ReviewedPublicEndpoint;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Holiday looks of the ERG Practice desktop app: the public "which one is on" and the operator upkeep. */
@RestController
public class AppThemeController {

    /** Public, unauthenticated: SecurityConfig and OpenApiConfig list it as permitAll. */
    static final String PUBLIC_CURRENT = "/api/v1/public/app-themes/current";
    static final String ADMIN = "/api/v1/admin/app-themes";

    private final AppThemeService themes;

    public AppThemeController(AppThemeService themes) {
        this.themes = themes;
    }

    /** The sign-in screen of the app asks this before anybody is logged in; it answers the same global data to everyone. */
    @GetMapping(PUBLIC_CURRENT)
    @ReviewedPublicEndpoint
    public ApiResponse<CurrentAppTheme> currentAppTheme(@RequestParam(required = false) String date, HttpServletRequest request) {
        return ok("Current app theme", themes.current(date), request);
    }

    @GetMapping(ADMIN)
    @AppThemeManage
    public ApiResponse<List<AppThemeDetail>> listAppThemes(HttpServletRequest request) {
        return ok("App themes", themes.list(), request);
    }

    @PostMapping(ADMIN)
    @AppThemeManage
    public ApiResponse<AppThemeDetail> createAppTheme(@RequestBody AppThemeRequest body, HttpServletRequest request) {
        return ok("App theme created", themes.create(body), request);
    }

    @PutMapping(ADMIN + "/{id}")
    @AppThemeManage
    public ApiResponse<AppThemeDetail> updateAppTheme(@PathVariable String id, @RequestBody AppThemeRequest body, HttpServletRequest request) {
        return ok("App theme updated", themes.update(id, body), request);
    }

    @DeleteMapping(ADMIN + "/{id}")
    @AppThemeManage
    public ApiResponse<Void> deleteAppTheme(@PathVariable String id, HttpServletRequest request) {
        themes.delete(id);
        return ok("App theme deleted", null, request);
    }

    private static <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request) {
        return ApiResponse.success(200, message, data, request.getRequestURI(), RequestCorrelation.current(request));
    }
}
