package com.erg.ergspringboot.users.web;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.UnauthorizedException;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.ReviewedPublicEndpoint;
import com.erg.ergspringboot.platform.security.SecurityUtils;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import com.erg.ergspringboot.users.UserAvatars;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Avatars: every signed-in account (students included) changes only its own; {@code DELETE /{id}/avatar} is the
 * admin take-down, gated by users.manage in SecurityConfig plus the account guard.
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserAvatarController {

    /** {@code avatarUrl} is null after a removal. */
    public record AvatarResponse(String avatarUrl) {}

    private final UserAvatars avatars;

    public UserAvatarController(UserAvatars avatars) {
        this.avatars = avatars;
    }

    @PostMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<AvatarResponse> upload(@RequestParam("avatar") MultipartFile avatar, HttpServletRequest request) {
        ErgPrincipal me = me();
        String url = avatars.replaceOwn(me.userId(), me.tenantId(), bytes(avatar));
        return ok(new AvatarResponse(url), request);
    }

    @DeleteMapping("/me/avatar")
    public ApiResponse<AvatarResponse> remove(HttpServletRequest request) {
        ErgPrincipal me = me();
        avatars.removeOwn(me.userId(), me.tenantId());
        return ok(new AvatarResponse(null), request);
    }

    @DeleteMapping("/{id}/avatar")
    public ApiResponse<AvatarResponse> removeFor(@PathVariable String id, HttpServletRequest request) {
        avatars.removeFor(me(), id);
        return ok(new AvatarResponse(null), request);
    }

    /**
     * Public by design: {@code <img>} on another origin carries no bearer token. The name is a random UUID that is
     * only handed to signed-in users, and a new upload gets a new name, so the bytes are immutable.
     */
    @GetMapping("/avatars/{file}")
    @ReviewedPublicEndpoint
    public ResponseEntity<byte[]> serve(@PathVariable String file) {
        return avatars.read(file)
                .map(bytes -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(365)).cachePrivate().immutable())
                        .header("X-Content-Type-Options", "nosniff")
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static ErgPrincipal me() {
        ErgPrincipal principal = SecurityUtils.principal();
        if (principal == null || principal.userId() == null || principal.userId().isBlank()) {
            throw new UnauthorizedException("missing authenticated user");
        }
        return principal;
    }

    private static byte[] bytes(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BadRequestException("Thiếu ảnh");
        try {
            return file.getBytes();
        } catch (IOException unreadable) {
            throw new BadRequestException("Ảnh không đọc được");
        }
    }

    private static <T> ApiResponse<T> ok(T data, HttpServletRequest request) {
        return ApiResponse.success(200, "Success", data, request.getRequestURI(), RequestCorrelation.current(request));
    }
}
