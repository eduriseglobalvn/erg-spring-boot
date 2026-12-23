package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentProgressRead;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityReader;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityResponses.HomeActivityResponse;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The charts of the admin and teacher home page in one read. The caller gets the classes in their scope: the whole
 * tenant for the admin, the classes they teach for a teacher. Same permission as the {@code activity:home} topic.
 */
@RestController
public class LmsHomeActivityController {

    private final HomeActivityReader reader;

    public LmsHomeActivityController(HomeActivityReader reader) {
        this.reader = reader;
    }

    @GetMapping("/api/v1/lms/home/activity")
    @LmsAssignmentProgressRead
    public ApiResponse<HomeActivityResponse> homeActivity(@RequestParam(required = false) Integer days,
                                                          @RequestParam(required = false) String schoolId,
                                                          HttpServletRequest request) {
        return ApiResponse.success(200, "Home activity loaded",
                reader.read(UserAccessContext.from(request), days, schoolId),
                request.getRequestURI(), RequestCorrelation.current(request));
    }
}
