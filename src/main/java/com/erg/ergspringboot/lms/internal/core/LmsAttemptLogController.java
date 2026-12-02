package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.lms.LmsAttemptLogOperations;
import com.erg.ergspringboot.lms.LmsAttemptLogOperations.AttemptLogResponse;
import com.erg.ergspringboot.lms.authorization.LmsAttemptLogRead;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/lms")
public class LmsAttemptLogController {

    private final LmsAttemptLogOperations attemptLog;

    public LmsAttemptLogController(LmsAttemptLogOperations attemptLog) {
        this.attemptLog = attemptLog;
    }

    /** Handed-in attempts of one student on an assignment; without {@code studentId} the caller's own. */
    @GetMapping("/assignments/{assignmentId}/attempts/handed-in")
    @LmsAttemptLogRead
    public ApiResponse<AttemptLogResponse> handedInAttempts(@PathVariable String assignmentId,
            @RequestParam(required = false) String studentId, HttpServletRequest request) {
        UserAccessContext access = UserAccessContext.from(request);
        return ApiResponse.success(200, "Attempt log loaded", attemptLog.attemptLog(assignmentId, studentId, access),
                request.getRequestURI(), com.erg.ergspringboot.platform.web.RequestCorrelation.current(request));
    }
}
