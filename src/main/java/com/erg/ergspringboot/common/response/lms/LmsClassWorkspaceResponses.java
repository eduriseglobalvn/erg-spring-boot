package com.erg.ergspringboot.common.response.lms;

import com.erg.ergspringboot.common.response.PageResponse;
import com.erg.ergspringboot.common.response.lms.LmsHomeworkWorkspaceResponses.AssignmentResourceResponse;
import java.time.OffsetDateTime;
import java.util.List;

public final class LmsClassWorkspaceResponses {

    private LmsClassWorkspaceResponses() {
    }

    public record ClassWorkspaceResponse(
            String tenantId,
            ClassInfoResponse classInfo,
            ClassScoreSummaryResponse scoreSummary,
            ClassRiskSummaryResponse riskSummary,
            PageResponse<StudentRosterItemResponse> students,
            PageResponse<AssignmentSummaryItemResponse> assignments
    ) {
    }

    public record ClassScoreSummaryResponse(
            int completedAttemptCount,
            int attemptedStudentCount,
            int averagePercent,
            int bestPercent
    ) {
    }

    public record ClassRiskSummaryResponse(
            int missingOverdueStudentCount,
            int lowScoreStudentCount,
            int inactiveStudentCount
    ) {
    }

    public record ClassInfoResponse(
            String id,
            String schoolId,
            String name,
            String grade,
            String academicYear,
            String status,
            String homeroomTeacherId,
            long studentCount,
            long assignmentCount,
            OffsetDateTime updatedAt
    ) {
    }

    /** A class with every student on its list, for the screens that pick students across classes. */
    public record ClassRosterResponse(
            String id,
            String schoolId,
            String name,
            String grade,
            List<StudentRosterItemResponse> students
    ) {
    }

    public record StudentRosterItemResponse(
            String id,
            String schoolId,
            String academicClassId,
            String studentCode,
            String fullName,
            String username,
            String authUserId,
            String email,
            String status,
            OffsetDateTime updatedAt,
            // Latest hand-in per assignment, averaged; null when the student has none or the viewer lacks lms.grade.read.
            Integer averagePercent,
            Integer completedAssignmentCount,
            // The assignment of the student's newest attempt in this class; null when they have none.
            String currentAssignmentTitle,
            String currentAttemptStatus,
            // The teacher's "Khoá tài khoản" (BUG-112) is on.
            boolean loginDisabled,
            // Set while a report that the student left waits for the academic office.
            OffsetDateTime withdrawalRequestedAt,
            String withdrawalReason
    ) {
    }

    public record AssignmentSummaryItemResponse(
            String id,
            String academicClassId,
            String quizId,
            String subjectId,
            OffsetDateTime dueAt,
            String status,
            String assignedBy,
            String recipientMode,
            List<AssignmentResourceResponse> resources,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            String title
    ) {
    }
}
