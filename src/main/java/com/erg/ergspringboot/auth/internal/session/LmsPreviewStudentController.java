package com.erg.ergspringboot.auth.internal.session;

import com.erg.ergspringboot.auth.AuthOperations;
import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.common.response.auth.AuthResponses.AuthResponse;
import com.erg.ergspringboot.lms.LmsOperationalOperations;
import com.erg.ergspringboot.lms.authorization.LmsStudentPreview;
import com.erg.ergspringboot.platform.security.TrustedClientIpResolver;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Xem như học sinh": a teacher signs in to the real student portal as the class's hidden test student
 * ("Học sinh thử", created on first use). reset=true archives it and starts a fresh one ("Làm lại từ đầu").
 */
@RestController
public class LmsPreviewStudentController {

    private final LmsOperationalOperations operations;
    private final AuthOperations auth;
    private final TrustedClientIpResolver clientIps;

    public LmsPreviewStudentController(LmsOperationalOperations operations, AuthOperations auth,
                                       TrustedClientIpResolver clientIps) {
        this.operations = operations;
        this.auth = auth;
        this.clientIps = clientIps;
    }

    @PostMapping("/api/v1/lms/classes/{classId}/preview-student/session")
    @LmsStudentPreview
    public ApiResponse<AuthResponse> session(
            @PathVariable String classId,
            @RequestParam(defaultValue = "false") boolean reset,
            HttpServletRequest request
    ) {
        UserAccessContext access = UserAccessContext.from(request);
        String studentUserId = operations.previewStudentLogin(access, classId, reset);
        AuthResponse data = auth.previewSession(studentUserId, new AuthClientContext(
                clientIps.resolve(request), request.getHeader("User-Agent"),
                AuthSessionLifecycleUseCase.PREVIEW_DEVICE + access.userId(), "Xem như học sinh", null));
        return ApiResponse.success(200, "Preview student session", data, request.getRequestURI(),
                RequestCorrelation.current(request));
    }
}
