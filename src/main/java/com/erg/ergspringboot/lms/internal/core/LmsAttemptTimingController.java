package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.lms.authorization.LmsSubmit;
import com.erg.ergspringboot.lms.internal.attempt.AttemptTimingQuery;
import com.erg.ergspringboot.lms.internal.attempt.AttemptTimingQuery.AttemptTimingResponse;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/lms")
public class LmsAttemptTimingController {

    private final AttemptTimingQuery query;

    public LmsAttemptTimingController(AttemptTimingQuery query) {
        this.query = query;
    }

    @GetMapping("/attempts/{attemptId}/timing")
    @LmsSubmit
    public ResponseEntity<ApiResponse<AttemptTimingResponse>> timing(@PathVariable String attemptId, HttpServletRequest request) {
        AttemptTimingResponse data = query.timing(attemptId, UserAccessContext.from(request));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(200, "Attempt timing loaded",
                data, request.getRequestURI(), RequestCorrelation.current(request)));
    }
}
