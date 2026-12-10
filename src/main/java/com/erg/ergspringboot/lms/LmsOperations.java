package com.erg.ergspringboot.lms;

import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.AttemptResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.ImportPortableResultRequest;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.ImportedAttemptResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.AttemptSubmitResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.AnswerResultResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.AssignmentProgressResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.AttemptDraftRequest;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.AttemptSyncRequest;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.AttemptSyncResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.ClassesBySchoolResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.EducationUnitListResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.ManualGradeRequest;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.ManualReviewResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.QuizDetailResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.QuizPackageResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.SaveAnswerRequest;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.StartAttemptRequest;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.StudentAssignmentListResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.StudentScoreListResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.SubmitAttemptRequest;
import com.erg.ergspringboot.common.request.quiz.AssignmentRequests.CreateAssignmentRequest;
import com.erg.ergspringboot.common.request.quiz.AssignmentRequests.StudentGroupRequest;
import com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateAssignmentRequest;
import com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateRecipientsRequest;
import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.CreateAssignmentResponse;
import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.ReassignPreview;
import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.StudentGroupResponse;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.lms.internal.core.LmsAssignmentCommandService;
import com.erg.ergspringboot.lms.internal.core.StudentGroupCommands;
import java.util.List;
import org.springframework.stereotype.Service;

/** Public LMS command facade for the attempt hot path. */
@Service
public class LmsOperations {
    private final LmsRuntimePort legacy;
    private final LmsAssignmentCommandService assignments;
    private final StudentGroupCommands groups;

    public LmsOperations(LmsRuntimePort legacy, LmsAssignmentCommandService assignments, StudentGroupCommands groups) {
        this.legacy = legacy;
        this.assignments = assignments;
        this.groups = groups;
    }

    public AttemptResponse startAttempt(String studentId, StartAttemptRequest request,
            String idempotencyKey, UserAccessContext access) {
        return legacy.startAttempt(studentId, request, idempotencyKey, access);
    }

    public AttemptSubmitResponse submitAttempt(String attemptId, SubmitAttemptRequest request,
            UserAccessContext access) {
        return legacy.submitAttempt(attemptId, request, access);
    }

    public ImportedAttemptResponse importPortableResult(ImportPortableResultRequest request, String assignmentId,
            String idempotencyKey, UserAccessContext access) {
        return legacy.importPortableResult(request, assignmentId, idempotencyKey, access);
    }

    public AttemptResponse gradeManualAnswer(String attemptId, String questionId, ManualGradeRequest request,
            UserAccessContext access) {
        return legacy.gradeManualAnswer(attemptId, questionId, request, access);
    }

    public ManualReviewResponse manualAnswers(String attemptId, UserAccessContext access) {
        return legacy.manualAnswers(attemptId, access);
    }

    public ReassignPreview reassignPreview(UserAccessContext access, String classId, String quizId, String title) {
        return assignments.reassignPreview(access, classId, quizId, title);
    }

    public CreateAssignmentResponse createAssignment(UserAccessContext access, String idempotencyKey,
            CreateAssignmentRequest request) {
        return assignments.create(access, idempotencyKey, request);
    }

    public void updateAssignment(UserAccessContext access, String assignmentId, UpdateAssignmentRequest request) {
        assignments.updateAssignment(access, assignmentId, request);
    }

    public CreateAssignmentResponse updateAssignmentRecipients(UserAccessContext access, String assignmentId,
            UpdateRecipientsRequest request) {
        return assignments.updateRecipients(access, assignmentId, request);
    }

    public void deleteAssignment(UserAccessContext access, String assignmentId, boolean purgeResults) {
        assignments.delete(access, assignmentId, purgeResults);
    }

    public StudentGroupResponse createStudentGroup(String tenantId, String userId, StudentGroupRequest request) {
        return groups.createGroup(tenantId, userId, request);
    }

    public StudentGroupResponse updateStudentGroup(String tenantId, String groupId, StudentGroupRequest request) {
        return groups.updateGroup(tenantId, groupId, request);
    }

    public void deleteStudentGroup(String tenantId, String groupId) {
        groups.deleteGroup(tenantId, groupId);
    }

    public StudentAssignmentListResponse listStudentAssignments(String studentId, UserAccessContext access,
            int page, int size) { return legacy.listStudentAssignments(studentId, access, page, size); }

    public StudentScoreListResponse listStudentScores(String studentId, UserAccessContext access, int page, int size) {
        return legacy.listStudentScores(studentId, access, page, size);
    }

    public com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.LatestSubmittedAttemptResponse latestSubmittedAttempt(
            String assignmentId, String studentId, UserAccessContext access) {
        return legacy.latestSubmittedAttempt(assignmentId, studentId, access);
    }

    public QuizPackageResponse getQuizPackage(String quizId, String assignmentId, UserAccessContext access) {
        return legacy.getQuizPackage(quizId, assignmentId, access);
    }

    public QuizDetailResponse getQuiz(String quizId, UserAccessContext access) { return legacy.getQuiz(quizId, access); }

    public AttemptResponse saveDraft(String attemptId, AttemptDraftRequest request, UserAccessContext access) {
        return legacy.saveDraft(attemptId, request, access);
    }

    public AnswerResultResponse saveAnswer(String attemptId, String questionId, SaveAnswerRequest request,
            UserAccessContext access) { return legacy.saveAnswer(attemptId, questionId, request, access); }

    public AttemptSyncResponse syncAttempt(String attemptId, AttemptSyncRequest request, UserAccessContext access) {
        return legacy.syncAttempt(attemptId, request, access);
    }

    public List<AttemptResponse> quizStudents(String quizId, UserAccessContext access) {
        return legacy.quizStudents(quizId, access);
    }

    public com.erg.ergspringboot.common.response.PageResponse<AttemptResponse> quizStudentsPage(
            String quizId, UserAccessContext access, int page, int size) {
        return legacy.quizStudentsPage(quizId, access, page, size);
    }

    public AssignmentProgressResponse assignmentProgress(String assignmentId, UserAccessContext access) {
        return legacy.assignmentProgress(assignmentId, access);
    }

    public EducationUnitListResponse listEducationUnits(UserAccessContext access) { return legacy.listEducationUnits(access); }

    public ClassesBySchoolResponse listClassesBySchool(String schoolId, UserAccessContext access) {
        return legacy.listClassesBySchool(schoolId, access);
    }
}
