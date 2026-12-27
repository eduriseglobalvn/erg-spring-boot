package com.erg.ergspringboot.elearning.internal.readmodel;

import com.erg.ergspringboot.users.persistence.DashboardUserFallbackRepository;
import com.erg.ergspringboot.elearning.api.StudentDashboardReadScope;
import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardAnnouncementCardResponse;
import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardAssignmentCardResponse;
import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardClassMembershipResponse;
import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardCourseCardResponse;
import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardNextActionResponse;
import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardProfileResponse;
import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardScoreSummaryResponse;
import com.erg.ergspringboot.lms.LmsResultRelease;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.users.persistence.DashboardUserFallbackRepository.UserFallback;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassLeaderboardRepository;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentEnrollment;
import com.erg.ergspringboot.lms.persistence.projection.AnnouncementCardProjection;
import com.erg.ergspringboot.lms.persistence.projection.StudentDashboardAssignmentProjection;
import com.erg.ergspringboot.lms.persistence.projection.StudentDashboardScoreSummaryProjection;
import com.erg.ergspringboot.elearning.internal.engagement.HandInXpReader;
import com.erg.ergspringboot.elearning.internal.engagement.LeaderboardXp;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure projection-to-card mapping and formatting rules for the student dashboard. */
final class StudentDashboardCards {

    private StudentDashboardCards() {
    }

    static List<StudentDashboardCourseCardResponse> toCourseCards(List<StudentDashboardAssignmentProjection> assignments) {
        Map<String, List<StudentDashboardAssignmentProjection>> bySubject = new LinkedHashMap<>();
        for (StudentDashboardAssignmentProjection assignment : assignments) {
            bySubject.computeIfAbsent(courseId(assignment), ignored -> new java.util.ArrayList<>()).add(assignment);
        }
        return bySubject.values().stream()
                .map(StudentDashboardCards::toCourseCard)
                .sorted(Comparator.comparing(StudentDashboardCourseCardResponse::updatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    static StudentDashboardCourseCardResponse toCourseCard(List<StudentDashboardAssignmentProjection> assignments) {
        StudentDashboardAssignmentProjection first = assignments.getFirst();
        OffsetDateTime now = OffsetDateTime.now();
        int progressPercent = (int) Math.round(assignments.stream()
                .filter(p -> resultsHeldUntil(p, now) == null)
                .map(StudentDashboardAssignmentProjection::latestAttemptPercent)
                .filter(percent -> percent != null && percent >= 0)
                .mapToDouble(Double::doubleValue)
                .average()
                .orElse(0D));
        OffsetDateTime updatedAt = assignments.stream()
                .map(StudentDashboardCards::latestUpdate)
                .filter(updated -> updated != null)
                .max(OffsetDateTime::compareTo)
                .orElse(null);
        return new StudentDashboardCourseCardResponse(
                courseId(first),
                first(first.subjectName(), first.subjectId(), "Class assignments"),
                inferCourseStatus(assignments),
                clampPercent(progressPercent),
                updatedAt
        );
    }

    static StudentDashboardAssignmentCardResponse toAssignmentCard(StudentDashboardAssignmentProjection projection) {
        return toAssignmentCard(projection, OffsetDateTime.now());
    }

    static StudentDashboardAssignmentCardResponse toAssignmentCard(StudentDashboardAssignmentProjection p, OffsetDateTime now) {
        return toAssignmentCard(p, now, Map.of(), Map.of());
    }

    /**
     * {@code grants}: assignment id to the extra attempts a teacher granted this student. {@code moduleQuestions}: quiz id to its
     * Module's questions, which price the topic's XP.
     */
    static StudentDashboardAssignmentCardResponse toAssignmentCard(StudentDashboardAssignmentProjection p, OffsetDateTime now,
            Map<String, Long> grants, Map<String, Integer> moduleQuestions) {
        OffsetDateTime dueAt = p.dueAt();
        boolean handedIn = p.handedInAt() != null;
        boolean pastDue = dueAt != null && now.isAfter(dueAt);
        Integer questions = p.questionCount() != null ? p.questionCount()
                : p.handedInTotalQuestions() != null ? p.handedInTotalQuestions() : p.latestTotalQuestions();
        boolean latestHandedIn = LmsStatePolicy.attemptIsCompleted(p.latestAttemptStatus());
        boolean open = p.latestAttemptStatus() != null && !latestHandedIn;
        Boolean onTime = !handedIn ? null : !Boolean.TRUE.equals(p.handedInLate()) && (dueAt == null || !p.handedInAt().isAfter(dueAt));
        // A "Kiểm tra" score stays hidden from the learner until the class test window ends (BUG-098).
        OffsetDateTime hold = resultsHeldUntil(p, now);
        boolean shown = hold == null;
        return new StudentDashboardAssignmentCardResponse(
                p.assignmentId(),
                p.quizId(),
                first(p.title(), p.subjectName(), p.subjectId(), "Untitled assignment"),
                assignmentStatus(p),
                dueAt,
                shown ? p.handedInPercent() : null,
                p.handedInAt(),
                p.subjectName(),
                p.teacherName(),
                questions,
                p.maxDurationMinutes() != null && p.maxDurationMinutes() > 0 ? p.maxDurationMinutes() : null,
                Assignment.KIND_TESTING.equals(Assignment.kindOf(p.kind())) ? "TEST" : "PRACTICE",
                open ? p.latestAnsweredCount() : null,
                shown ? p.handedInScore() : null,
                shown ? p.handedInMaxScore() : null,
                shown && handedIn && p.handedInCorrectCount() != null ? p.handedInCorrectCount().intValue() : null,
                p.handedInTotalQuestions(),
                p.attemptCount() == null ? 0 : p.attemptCount().intValue(),
                onTime,
                Boolean.TRUE.equals(onTime) && dueAt != null ? Math.max(0, Duration.between(p.handedInAt(), dueAt).toMinutes()) : null,
                handedIn ? 0 : LeaderboardXp.maxHandInXp(
                        HandInXpReader.topicXp(p.questionCount(), p.quizId() == null ? null : moduleQuestions.get(p.quizId())), !pastDue),
                null, // there is no late-submission window policy; an attempt in progress gets the server grace only
                pastDue,
                latestHandedIn,
                shown ? p.bestPercent() : null,
                hold,
                assignedAt(p),
                p.startAt(),
                mayHaveRetake(p, now) && nullToZero(p.attemptCount()) <= grants.getOrDefault(p.assignmentId(), 0L)
        );
    }

    /** A handed-in "Kiểm tra" still before its deadline: only then can a teacher's grant open one more attempt (the plain limit is one). */
    static boolean mayHaveRetake(StudentDashboardAssignmentProjection p, OffsetDateTime now) {
        return Assignment.KIND_TESTING.equals(Assignment.kindOf(p.kind())) && LmsStatePolicy.attemptIsCompleted(p.latestAttemptStatus())
                && (p.dueAt() == null || !now.isAfter(p.dueAt()));
    }

    /** Creation time, or the open time when the teacher scheduled it later; null when neither is known. */
    static OffsetDateTime assignedAt(StudentDashboardAssignmentProjection p) {
        if (p.createdAt() == null) return p.startAt();
        return p.startAt() != null && p.startAt().isAfter(p.createdAt()) ? p.startAt() : p.createdAt();
    }

    /** When a "Kiểm tra" score becomes visible to the learner, while that is still ahead (BUG-098); else null. */
    static OffsetDateTime resultsHeldUntil(StudentDashboardAssignmentProjection p, OffsetDateTime now) {
        return LmsResultRelease.heldUntil(LmsResultRelease.releaseAt(p.kind(), p.startAt(), p.dueAt(), p.maxDurationMinutes()), now);
    }

    static StudentDashboardNextActionResponse toNextAction(StudentDashboardAssignmentProjection projection) {
        return new StudentDashboardNextActionResponse(
                projection.assignmentId() + ":next",
                "assignment",
                actionLabel(projection),
                projection.assignmentId(),
                projection.dueAt()
        );
    }

    static StudentDashboardAnnouncementCardResponse toAnnouncementCard(AnnouncementCardProjection projection) {
        return new StudentDashboardAnnouncementCardResponse(
                first(projection.id(), "announcement"),
                first(projection.title(), "Announcement"),
                first(projection.content(), ""),
                Boolean.TRUE.equals(projection.pinned()),
                projection.publishedAt(),
                projection.updatedAt()
        );
    }

    static StudentDashboardProfileResponse toProfile(
            StudentDashboardReadScope scope,
            UserFallback user,
            Student student,
            String selectedClassId,
            ClassLeaderboardRepository.ClassCard classCard
    ) {
        return new StudentDashboardProfileResponse(
                scope.userId(),
                student == null ? null : student.getId(),
                student == null ? null : student.getStudentCode(),
                first(
                        student == null ? null : student.getFullName(),
                        user == null ? null : user.getFullName()
                ),
                first(
                        student == null ? null : student.getEmail(),
                        user == null ? null : user.getEmail()
                ),
                student == null ? null : student.getSchoolId(),
                selectedClassId,
                first(
                        student == null ? null : student.getStatus(),
                        user == null ? null : user.getStatus()
                ),
                student == null ? null : student.getUpdatedAt(),
                classCard != null && classCard.getLeaderboardEnabled(),
                classCard == null ? null : classCard.getClassName(),
                classCard == null ? null : classCard.getSchoolName()
        );
    }

    static StudentDashboardClassMembershipResponse toClassMembership(
            Student student,
            String classId,
            StudentEnrollment enrollment,
            Classroom classroom
    ) {
        return new StudentDashboardClassMembershipResponse(
                classId,
                first(classroom == null ? null : classroom.getName(), classId),
                first(
                        classroom == null ? null : classroom.getSchoolId(),
                        enrollment == null ? null : enrollment.getSchoolId(),
                        student.getSchoolId()
                ),
                classroom == null ? null : blankToNull(classroom.getGrade()),
                first(
                        enrollment == null ? null : enrollment.getAcademicYear(),
                        classroom == null ? null : classroom.getAcademicYear()
                ),
                first(enrollment == null ? null : enrollment.getStatus(), "ENROLLED")
        );
    }

    static StudentDashboardScoreSummaryResponse toScoreSummary(StudentDashboardScoreSummaryProjection projection) {
        if (projection == null) {
            return emptyScoreSummary();
        }
        return new StudentDashboardScoreSummaryResponse(
                boundedInt(nullToZero(projection.completedAttemptCount())),
                boundedInt(nullToZero(projection.attemptedAssignmentCount())),
                boundedInt(nullToZero(projection.passedAttemptCount())),
                clampPercent(roundPercent(projection.averagePercent())),
                clampPercent(roundPercent(projection.bestPercent()))
        );
    }

    static StudentDashboardScoreSummaryResponse emptyScoreSummary() {
        return new StudentDashboardScoreSummaryResponse(0, 0, 0, 0, 0);
    }

    static boolean isPendingAction(StudentDashboardAssignmentProjection projection) {
        return LmsStatePolicy.assignmentIsPendingAction(projection.status(), projection.latestAttemptStatus());
    }

    static String assignmentStatus(StudentDashboardAssignmentProjection projection) {
        return LmsStatePolicy.learnerAssignmentStatus(projection.status(), projection.latestAttemptStatus());
    }

    static String inferCourseStatus(List<StudentDashboardAssignmentProjection> assignments) {
        boolean hasPending = assignments.stream().anyMatch(StudentDashboardCards::isPendingAction);
        if (hasPending) {
            return "active";
        }
        return assignments.stream()
                .map(StudentDashboardAssignmentProjection::status)
                .map(StudentDashboardCards::blankToNull)
                .filter(status -> status != null)
                .findFirst()
                .orElse("active");
    }

    static OffsetDateTime latestUpdate(StudentDashboardAssignmentProjection projection) {
        if (projection.latestAttemptUpdatedAt() != null) {
            return projection.latestAttemptUpdatedAt();
        }
        return projection.assignmentUpdatedAt();
    }

    static String actionLabel(StudentDashboardAssignmentProjection projection) {
        String title = first(projection.title(), projection.subjectName(), projection.subjectId(), "assignment");
        return projection.latestAttemptId() == null ? "Start " + title : "Continue " + title;
    }

    static String courseId(StudentDashboardAssignmentProjection projection) {
        return first(projection.subjectId(), "class:" + projection.academicClassId());
    }

    static int clampPercent(int percent) {
        return Math.max(0, Math.min(100, percent));
    }

    static int boundedInt(long value) {
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(0, value);
    }

    static long nullToZero(Long value) {
        return value == null ? 0L : value;
    }

    static int roundPercent(Double percent) {
        return percent == null ? 0 : (int) Math.round(percent);
    }

    static String first(String... values) {
        for (String value : values) {
            String normalized = blankToNull(value);
            if (normalized != null) {
                return normalized;
            }
        }
        return null;
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
