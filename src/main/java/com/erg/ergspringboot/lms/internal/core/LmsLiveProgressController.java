package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.lms.LmsLiveProgressActions;
import com.erg.ergspringboot.lms.LmsLiveProgressOperations;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.LiveProgressQuestions;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.ReminderRequest;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.ReminderResponse;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.Reminders;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.RetakeGrant;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.StudentActivity;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentAssign;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentProgressRead;
import com.erg.ergspringboot.lms.authorization.LmsAttemptGrade;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Teacher reads and actions (remind, grant a retake) behind the live progress page. Same permission and class scope as the progress query and the
 * {@code progress:} realtime topic; the questions read carries answer keys, so a student token never passes.
 */
@RestController
public class LmsLiveProgressController {

    private final LmsLiveProgressOperations live;
    private final LmsLiveProgressActions actions;

    public LmsLiveProgressController(LmsLiveProgressOperations live, LmsLiveProgressActions actions) {
        this.live = live;
        this.actions = actions;
    }

    @GetMapping("/api/v1/lms/assignments/{assignmentId}/progress/questions")
    @LmsAssignmentProgressRead
    public ApiResponse<LiveProgressQuestions> questions(@PathVariable String assignmentId, HttpServletRequest request) {
        return ok("Assignment questions loaded", live.questions(assignmentId, UserAccessContext.from(request)), request);
    }

    @GetMapping("/api/v1/lms/assignments/{assignmentId}/progress/students/{studentId}")
    @LmsAssignmentProgressRead
    public ApiResponse<StudentActivity> student(@PathVariable String assignmentId, @PathVariable String studentId,
                                                @RequestParam(required = false) String attemptId,
                                                HttpServletRequest request) {
        return ok("Student activity loaded",
                live.student(assignmentId, studentId, attemptId, UserAccessContext.from(request)), request);
    }

    @GetMapping("/api/v1/lms/assignments/{assignmentId}/progress/reminders")
    @LmsAssignmentProgressRead
    public ApiResponse<Reminders> reminders(@PathVariable String assignmentId, HttpServletRequest request) {
        return ok("Reminders loaded", actions.reminders(assignmentId, UserAccessContext.from(request)), request);
    }

    @PostMapping("/api/v1/lms/assignments/{assignmentId}/progress/reminders")
    @LmsAssignmentAssign // a write: the teacher who hands out the work may chase it
    public ApiResponse<ReminderResponse> remind(@PathVariable String assignmentId, @RequestBody ReminderRequest body,
                                                HttpServletRequest request) {
        return ok("Reminders sent", actions.remind(assignmentId, body == null ? null : body.studentIds(),
                UserAccessContext.from(request)), request);
    }

    @PostMapping("/api/v1/lms/assignments/{assignmentId}/progress/students/{studentId}/retake")
    @LmsAttemptGrade // a write that changes which hand-in is scored
    public ApiResponse<RetakeGrant> retake(@PathVariable String assignmentId, @PathVariable String studentId,
                                           HttpServletRequest request) {
        return ok("Retake granted", actions.grantRetake(assignmentId, studentId, UserAccessContext.from(request)), request);
    }

    private static <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request) {
        return ApiResponse.success(200, message, data, request.getRequestURI(), RequestCorrelation.current(request));
    }
}
