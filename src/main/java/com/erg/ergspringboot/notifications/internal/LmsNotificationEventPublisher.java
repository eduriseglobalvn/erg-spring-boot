package com.erg.ergspringboot.notifications.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.erg.ergspringboot.lms.LmsNotificationProjection.Submitter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.Map;

/**
 * Publisher that hooks LMS domain events to the notification system.
 *
 * Each method accepts the relevant domain event parameters, builds a
 * {@link NotificationCommand}, and delegates to
 * {@link NotificationCommandService#enqueue(NotificationCommand)}.
 * Event-driven methods ({@code assignmentCreated}, {@code attemptSubmitted}, {@code supportNeededLowScore})
 * take the module event id as idempotency key and let failures propagate so the event is redelivered;
 * the scheduled-job placeholders log failures and never propagate.
 *
 * Event types map to §9 Event Catalog V1:
 * <ul>
 *   <li>{@code ASSIGNMENT_CREATED}</li>
 *   <li>{@code ASSIGNMENT_DUE_SOON} (scheduled-job placeholder)</li>
 *   <li>{@code ASSIGNMENT_OVERDUE} (scheduled-job placeholder)</li>
 *   <li>{@code ATTEMPT_SUBMITTED} / {@code ATTEMPT_SUBMITTED_LATE}</li>
 *   <li>{@code ASSIGNMENT_DEADLINE_PASSED} (teacher-facing, from {@code AssignmentDeadlineJob})</li>
 *   <li>{@code SUPPORT_NEEDED_LOW_SCORE}</li>
 * </ul>
 *
 * <p>{@code LmsLearningEventConsumer} maps {@code LmsAssignmentCreated} and {@code LmsAttemptSubmitted}
 * onto these methods; the due-soon/overdue jobs are not built yet. Teaching-schedule notifications are
 * delivered by {@code CalendarBatchPublishedConsumer} as {@code SCHEDULE_PUBLISHED}.</p>
 */
@Service
public class LmsNotificationEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LmsNotificationEventPublisher.class);

    private final NotificationCommandService notificationCommandService;

    public LmsNotificationEventPublisher(NotificationCommandService notificationCommandService) {
        this.notificationCommandService = notificationCommandService;
    }

    // -------------------------------------------------------------------------
    // ASSIGNMENT_CREATED
    // -------------------------------------------------------------------------

    /**
     * Notify all students in the class when a new assignment is created.
     *
     * @param tenantId        tenant scope
     * @param assignmentId    identifier of the created assignment
     * @param assignmentTitle display title of the assignment
     * @param classId         identifier of the target class
     * @param studentUserIds  user IDs of enrolled students
     * @param createdBy       user ID of the creator
     */
    public void assignmentCreated(
            String idempotencyKey,
            String tenantId,
            String assignmentId,
            String assignmentTitle,
            String classId,
            List<String> studentUserIds,
            String createdBy
    ) {
        if (studentUserIds == null || studentUserIds.isEmpty()) {
            return;
        }
        String title = "Bài tập mới: " + safeLabel(assignmentTitle);
        String bodyPreview = "Có bài tập mới được giao cho lớp. Vui lòng kiểm tra và hoàn thành đúng hạn.";

        NotificationCommand command = new NotificationCommand(
                tenantId,
                createdBy,
                idempotencyKey,
                "ASSIGNMENT_CREATED",
                "assignment",
                assignmentId,
                title,
                bodyPreview,
                null,                           // actionUrl
                "normal",
                NotificationCommandService.STUDENT_PORTAL,
                studentUserIds,
                null,                           // topicName
                Map.of("assignmentId", assignmentId, "classId", classId)
        );

        notificationCommandService.enqueue(command);
        log.info("ASSIGNMENT_CREATED notification enqueued for assignment {} targeting {} students",
                assignmentId, studentUserIds.size());
    }

    // -------------------------------------------------------------------------
    // ASSIGNMENT_DUE_SOON (scheduled-job placeholder)
    // -------------------------------------------------------------------------

    /**
     * Placeholder for the scheduled job that reminds students of upcoming
     * assignment deadlines.
     *
     * @param tenantId        tenant scope
     * @param assignmentId    identifier of the assignment
     * @param assignmentTitle display title of the assignment
     * @param dueAt           ISO-8601 due-date string
     * @param studentUserIds  user IDs of enrolled students
     */
    public void assignmentDueSoon(
            String tenantId,
            String assignmentId,
            String assignmentTitle,
            String dueAt,
            List<String> studentUserIds
    ) {
        if (studentUserIds == null || studentUserIds.isEmpty()) {
            return;
        }
        try {
            String title = "Sắp đến hạn: " + safeLabel(assignmentTitle);
            String bodyPreview = "Bài tập \"" + safeLabel(assignmentTitle)
                    + "\" sắp đến hạn vào " + safeLabel(dueAt) + ". Vui lòng nộp bài đúng thời gian.";

            NotificationCommand command = new NotificationCommand(
                    tenantId,
                    null,                           // createdBy: no system row in users
                    null,                           // idempotencyKey
                    "ASSIGNMENT_DUE_SOON",
                    "assignment",
                    assignmentId,
                    title,
                    bodyPreview,
                    null,                           // actionUrl
                    "normal",
                    NotificationCommandService.STUDENT_PORTAL,
                    studentUserIds,
                    null,                           // topicName
                    Map.of("assignmentId", assignmentId, "dueAt", safeLabel(dueAt))
            );

            notificationCommandService.enqueue(command);
            log.info("ASSIGNMENT_DUE_SOON notification enqueued for assignment {} targeting {} students",
                    assignmentId, studentUserIds.size());
        } catch (Exception e) {
            log.warn("Failed to emit ASSIGNMENT_DUE_SOON notification for assignment {}: {}",
                    assignmentId, e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // ASSIGNMENT_OVERDUE (scheduled-job placeholder)
    // -------------------------------------------------------------------------

    /**
     * Placeholder for the scheduled job that notifies students whose
     * assignment submissions are past the deadline.
     *
     * @param tenantId        tenant scope
     * @param assignmentId    identifier of the assignment
     * @param assignmentTitle display title of the assignment
     * @param dueAt           ISO-8601 due-date string
     * @param studentUserIds  user IDs of overdue students
     */
    public void assignmentOverdue(
            String tenantId,
            String assignmentId,
            String assignmentTitle,
            String dueAt,
            List<String> studentUserIds
    ) {
        if (studentUserIds == null || studentUserIds.isEmpty()) {
            return;
        }
        try {
            String title = "Quá hạn: " + safeLabel(assignmentTitle);
            String bodyPreview = "Bài tập \"" + safeLabel(assignmentTitle)
                    + "\" đã quá hạn vào " + safeLabel(dueAt) + ". Vui lòng nộp bài sớm nhất có thể.";

            NotificationCommand command = new NotificationCommand(
                    tenantId,
                    null,                           // createdBy: no system row in users
                    null,                           // idempotencyKey
                    "ASSIGNMENT_OVERDUE",
                    "assignment",
                    assignmentId,
                    title,
                    bodyPreview,
                    null,                           // actionUrl
                    "high",
                    NotificationCommandService.STUDENT_PORTAL,
                    studentUserIds,
                    null,                           // topicName
                    Map.of("assignmentId", assignmentId, "dueAt", safeLabel(dueAt))
            );

            notificationCommandService.enqueue(command);
            log.info("ASSIGNMENT_OVERDUE notification enqueued for assignment {} targeting {} students",
                    assignmentId, studentUserIds.size());
        } catch (Exception e) {
            log.warn("Failed to emit ASSIGNMENT_OVERDUE notification for assignment {}: {}",
                    assignmentId, e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // ATTEMPT_SUBMITTED
    // -------------------------------------------------------------------------

    /**
     * Notify teacher(s) when a student submits an attempt for an assignment.
     *
     * @param tenantId        tenant scope
     * @param assignmentId    identifier of the assignment
     * @param assignmentTitle display title of the assignment
     * @param attemptId       identifier of the submitted attempt
     * @param studentId       lms_students id of the submitting student (kept in the payload)
     * @param student         name, login account (users.id, recorded as created_by; may be null), class and school
     * @param teacherUserIds  user IDs of the teachers to notify
     * @param late            submitted after the due time: sent as {@code ATTEMPT_SUBMITTED_LATE} so teachers can
     *                        keep late submissions while muting on-time ones
     */
    public void attemptSubmitted(
            String idempotencyKey,
            String tenantId,
            String assignmentId,
            String assignmentTitle,
            String attemptId,
            String studentId,
            Submitter student,
            List<String> teacherUserIds,
            boolean late
    ) {
        if (teacherUserIds == null || teacherUserIds.isEmpty()) {
            return;
        }
        if (!late) {
            // One notification per on-time hand-in and per practice redo was spam, so it is off until the
            // teacher switches it on in the notification settings (owner, 07/12/2026).
            teacherUserIds = notificationCommandService.optedIn(tenantId, "lms", "ATTEMPT_SUBMITTED", teacherUserIds);
            if (teacherUserIds.isEmpty()) {
                return;
            }
        }
        String title = (late ? "Nộp bài trễ hạn: " : "Bài làm đã được nộp: ") + safeLabel(assignmentTitle);
        String bodyPreview = "Học sinh " + safeLabel(student.fullName()) + classLabel(student)
                + (late ? " đã nộp trễ hạn bài \"" : " đã nộp bài cho \"") + safeLabel(assignmentTitle) + "\".";
        Map<String, String> data = new HashMap<>(Map.of(
                "assignmentId", assignmentId,
                "attemptId", attemptId,
                "studentId", studentId));
        if (student.classId() != null) data.put("classId", student.classId());
        if (student.className() != null) data.put("className", student.className());
        if (student.schoolName() != null) data.put("schoolName", student.schoolName());

        NotificationCommand command = new NotificationCommand(
                tenantId,
                student.userId(),
                idempotencyKey,
                late ? "ATTEMPT_SUBMITTED_LATE" : "ATTEMPT_SUBMITTED",
                "attempt",
                attemptId,
                title,
                bodyPreview,
                null,                           // actionUrl
                "normal",
                "lms",
                teacherUserIds,
                null,                           // topicName
                data
        );

        notificationCommandService.enqueue(command);
        log.info("ATTEMPT_SUBMITTED notification enqueued for attempt {} from student {}",
                attemptId, studentId);
    }

    // -------------------------------------------------------------------------
    // ASSIGNMENT_DEADLINE_PASSED
    // -------------------------------------------------------------------------

    /**
     * Tell the assigning teacher that the deadline passed with students still missing. The key is fixed per
     * assignment, so a rerun of {@code AssignmentDeadlineJob} (restart, second instance) never sends it twice.
     */
    public void assignmentDeadlinePassed(
            String tenantId,
            String assignmentId,
            String assignmentTitle,
            String classId,
            String teacherUserId,
            long notSubmitted,
            long total
    ) {
        String title = "Hết hạn: " + safeLabel(assignmentTitle);
        String bodyPreview = notSubmitted + "/" + total + " học sinh chưa nộp bài \"" + safeLabel(assignmentTitle)
                + "\" khi đã hết hạn.";
        notificationCommandService.enqueue(new NotificationCommand(
                tenantId,
                null,                           // createdBy: no system row in users
                AssignmentDeadlineJob.dedupeKey(assignmentId),
                "ASSIGNMENT_DEADLINE_PASSED",
                "assignment",
                assignmentId,
                title,
                bodyPreview,
                null,                           // actionUrl
                "normal",
                "lms",
                List.of(teacherUserId),
                null,                           // topicName
                Map.of(
                        "assignmentId", assignmentId,
                        "classId", classId == null ? "" : classId,
                        "notSubmitted", String.valueOf(notSubmitted),
                        "total", String.valueOf(total)
                )
        ));
    }

    // -------------------------------------------------------------------------
    // SUPPORT_NEEDED_LOW_SCORE
    // -------------------------------------------------------------------------

    /**
     * Notify teacher(s) and/or support staff when a student scores low on
     * an assignment attempt.
     *
     * @param tenantId        tenant scope
     * @param assignmentId    identifier of the assignment
     * @param assignmentTitle display title of the assignment
     * @param attemptId       identifier of the graded attempt
     * @param studentId       lms_students id of the student (kept in the payload)
     * @param student         who scored low: name, login account (recorded as created_by; may be null), class, school
     * @param score           numeric score achieved
     * @param maxScore        maximum possible score
     * @param recipientUserIds user IDs of teachers / support staff to notify
     */
    public void supportNeededLowScore(
            String idempotencyKey,
            String tenantId,
            String assignmentId,
            String assignmentTitle,
            String attemptId,
            String studentId,
            Submitter student,
            double score,
            double maxScore,
            List<String> recipientUserIds
    ) {
        if (recipientUserIds == null || recipientUserIds.isEmpty()) {
            return;
        }
        // A teacher runs many classes and schools: name the class and school, not only the student.
        String who = safeLabel(student.fullName()) + classLabel(student);
        String title = "Cần hỗ trợ: " + who + " - " + safeLabel(assignmentTitle);
        String bodyPreview = "Học sinh " + who
                + " đạt điểm thấp (" + formatScore(score) + "/" + formatScore(maxScore)
                + ") cho bài tập \"" + safeLabel(assignmentTitle) + "\". Vui lòng xem xét hỗ trợ.";
        Map<String, String> data = new HashMap<>(Map.of(
                "assignmentId", assignmentId,
                "attemptId", attemptId,
                "studentId", studentId,
                "score", String.valueOf(score),
                "maxScore", String.valueOf(maxScore)));
        if (student.classId() != null) data.put("classId", student.classId());
        if (student.className() != null) data.put("className", student.className());
        if (student.schoolName() != null) data.put("schoolName", student.schoolName());

        NotificationCommand command = new NotificationCommand(
                tenantId,
                student.userId(),
                idempotencyKey,
                "SUPPORT_NEEDED_LOW_SCORE",
                "attempt",
                attemptId,
                title,
                bodyPreview,
                null,                           // actionUrl
                "high",
                "lms",
                recipientUserIds,
                null,                           // topicName
                data
        );

        notificationCommandService.enqueue(command);
        log.info("SUPPORT_NEEDED_LOW_SCORE notification enqueued for attempt {} student {} score {}/{}",
                attemptId, studentId, formatScore(score), formatScore(maxScore));
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private static String safeLabel(String value) {
        return value == null || value.isBlank() ? "" : value.trim();
    }

    /** " (lớp 3/1 – Trường TH X)", skipping the unknown parts; empty when both are unknown. */
    static String classLabel(Submitter student) {
        String className = safeLabel(student.className());
        String schoolName = safeLabel(student.schoolName());
        if (!className.isEmpty() && !className.toLowerCase(Locale.ROOT).startsWith("lớp")) {
            className = "lớp " + className;
        }
        String joined = Stream.of(className, schoolName).filter(part -> !part.isEmpty())
                .collect(Collectors.joining(" – "));
        return joined.isEmpty() ? "" : " (" + joined + ")";
    }

    private static String formatScore(double score) {
        if (score == Math.floor(score)) {
            return String.valueOf((int) score);
        }
        return String.format("%.1f", score);
    }
}
