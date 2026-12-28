package com.erg.ergspringboot.lms.internal.practice;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentCreate;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentDelete;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentProgressRead;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentReadSelf;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentUpdate;
import com.erg.ergspringboot.lms.authorization.LmsAttemptGrade;
import com.erg.ergspringboot.lms.authorization.LmsSubmit;
import com.erg.ergspringboot.lms.authorization.PracticeExamPublish;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.CreatePracticeAssignmentsRequest;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.MyPracticeAssignment;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeAssignment;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeAttempt;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeExam;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeProgress;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeRetakeGrant;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.SubmitPracticeAttemptRequest;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.SubmitPracticeAttemptResponse;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.UpdatePracticeAssignmentRequest;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Practice assignments of the ERG Practice desktop app (hands-on Office exams graded on the student's PC).
 * Students reach all of {@code /api/v1/lms}, so every teacher route carries its own permission and a class scope check.
 */
@RestController
@RequestMapping("/api/v1/lms/practice")
public class LmsPracticeController {

    private final PracticeAssignmentService assignments;
    private final PracticeAttemptService attempts;
    private final PracticeFileService files;

    public LmsPracticeController(PracticeAssignmentService assignments, PracticeAttemptService attempts, PracticeFileService files) {
        this.assignments = assignments;
        this.attempts = attempts;
        this.files = files;
    }

    @GetMapping("/exams")
    @LmsAssignmentCreate
    public ApiResponse<List<PracticeExam>> listPracticeExams(HttpServletRequest request) {
        return ok("Practice exams", files.exams(UserAccessContext.from(request)), request);
    }

    @PutMapping(value = "/exams/{examId}/package", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @PracticeExamPublish
    public ApiResponse<PracticeExam> publishPracticeExam(@PathVariable String examId, @RequestParam String title, @RequestParam String course,
                                                         @RequestParam String app, @RequestParam Integer minutes, @RequestParam Integer taskCount,
                                                         @RequestParam Integer passScore, @RequestBody byte[] body, HttpServletRequest request) {
        return ok("Practice exam stored", files.publish(UserAccessContext.from(request), examId, title,
                course, app, minutes, taskCount, passScore, body), request);
    }

    @GetMapping("/assignments/{id}/package")
    @LmsAssignmentReadSelf
    public ResponseEntity<byte[]> practiceAssignmentPackage(@PathVariable String id, HttpServletRequest request) {
        return zip(files.packageFor(UserAccessContext.from(request), id));
    }

    @PutMapping(value = "/assignments/{id}/attempts/{clientAttemptId}/files", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @LmsSubmit
    public ApiResponse<Void> storePracticeAttemptFiles(@PathVariable String id, @PathVariable String clientAttemptId, @RequestBody byte[] body,
                                                       HttpServletRequest request) {
        files.storeWork(UserAccessContext.from(request), id, clientAttemptId, body);
        return ok("Practice documents stored", null, request);
    }

    @GetMapping("/assignments/{id}/attempts/{attemptId}/files")
    @LmsAssignmentProgressRead
    public ResponseEntity<byte[]> practiceAttemptFiles(@PathVariable String id, @PathVariable String attemptId, HttpServletRequest request) {
        return zip(files.work(UserAccessContext.from(request), id, attemptId));
    }

    @PostMapping("/assignments")
    @LmsAssignmentCreate
    public ApiResponse<List<PracticeAssignment>> createPracticeAssignments(@RequestBody CreatePracticeAssignmentsRequest body, HttpServletRequest request) {
        return ok("Practice assignments created", assignments.create(UserAccessContext.from(request), body), request);
    }

    @GetMapping("/assignments")
    @LmsAssignmentProgressRead
    public ApiResponse<List<PracticeAssignment>> listPracticeAssignments(@RequestParam(required = false) String classId, HttpServletRequest request) {
        return ok("Practice assignments", assignments.list(UserAccessContext.from(request), classId), request);
    }

    @GetMapping("/assignments/{id}/progress")
    @LmsAssignmentProgressRead
    public ApiResponse<PracticeProgress> practiceProgress(@PathVariable String id, HttpServletRequest request) {
        return ok("Practice progress", assignments.progress(UserAccessContext.from(request), id), request);
    }

    @GetMapping("/assignments/{id}/students/{studentId}/attempts")
    @LmsAssignmentProgressRead
    public ApiResponse<List<PracticeAttempt>> practiceStudentAttempts(@PathVariable String id, @PathVariable String studentId,
                                                              HttpServletRequest request) {
        return ok("Practice attempts", assignments.attempts(UserAccessContext.from(request), id, studentId), request);
    }

    @PostMapping("/assignments/{id}/students/{studentId}/retake")
    @LmsAttemptGrade // as the quiz retake: a write that changes which hand-in is scored
    public ApiResponse<PracticeRetakeGrant> grantPracticeRetake(@PathVariable String id, @PathVariable String studentId, HttpServletRequest request) {
        return ok("Retake granted", assignments.retake(UserAccessContext.from(request), id, studentId), request);
    }

    @PatchMapping("/assignments/{id}")
    @LmsAssignmentUpdate
    public ApiResponse<PracticeAssignment> updatePracticeAssignment(@PathVariable String id, @RequestBody UpdatePracticeAssignmentRequest body,
                                                  HttpServletRequest request) {
        return ok("Practice assignment updated", assignments.update(UserAccessContext.from(request), id, body), request);
    }

    @DeleteMapping("/assignments/{id}")
    @LmsAssignmentDelete
    public ApiResponse<Void> deletePracticeAssignment(@PathVariable String id, HttpServletRequest request) {
        assignments.delete(UserAccessContext.from(request), id);
        return ok("Practice assignment deleted", null, request);
    }

    @GetMapping("/me/assignments")
    @LmsAssignmentReadSelf
    public ApiResponse<List<MyPracticeAssignment>> myPracticeAssignments(HttpServletRequest request) {
        return ok("My practice assignments", attempts.mine(UserAccessContext.from(request)), request);
    }

    @PostMapping("/assignments/{id}/attempts")
    @LmsSubmit
    public ApiResponse<SubmitPracticeAttemptResponse> submitPracticeAttempt(@PathVariable String id, @RequestBody SubmitPracticeAttemptRequest body,
                                                     HttpServletRequest request) {
        return ok("Practice attempt stored", attempts.submit(UserAccessContext.from(request), id, body), request);
    }

    private static ResponseEntity<byte[]> zip(byte[] body) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header("X-Content-Type-Options", "nosniff").body(body);
    }

    private static <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request) {
        return ApiResponse.success(200, message, data, request.getRequestURI(), RequestCorrelation.current(request));
    }
}
