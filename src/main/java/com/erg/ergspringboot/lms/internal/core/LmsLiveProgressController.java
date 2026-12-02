package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.lms.LmsLiveProgressOperations;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.LiveProgressQuestions;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.StudentActivity;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentProgressRead;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Teacher reads behind the live progress page. Same permission and class scope as the progress query and the
 * {@code progress:} realtime topic; the questions read carries answer keys, so a student token never passes.
 */
@RestController
public class LmsLiveProgressController {

    private final LmsLiveProgressOperations live;

    public LmsLiveProgressController(LmsLiveProgressOperations live) {
        this.live = live;
    }

    @GetMapping("/api/v1/lms/assignments/{assignmentId}/progress/questions")
    @LmsAssignmentProgressRead
    public ApiResponse<LiveProgressQuestions> questions(@PathVariable String assignmentId, HttpServletRequest request) {
        return ok("Assignment questions loaded", live.questions(assignmentId, UserAccessContext.from(request)), request);
    }

    @GetMapping("/api/v1/lms/assignments/{assignmentId}/progress/students/{studentId}")
    @LmsAssignmentProgressRead
    public ApiResponse<StudentActivity> student(@PathVariable String assignmentId, @PathVariable String studentId,
                                                HttpServletRequest request) {
        return ok("Student activity loaded",
                live.student(assignmentId, studentId, UserAccessContext.from(request)), request);
    }

    private static <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request) {
        return ApiResponse.success(200, message, data, request.getRequestURI(), RequestCorrelation.current(request));
    }
}
