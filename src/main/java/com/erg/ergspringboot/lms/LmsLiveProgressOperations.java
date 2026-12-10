package com.erg.ergspringboot.lms;

import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionQuestion;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.AttemptActivityEntry;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.LiveProgressQuestions;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.QuestionDigest;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.StudentActivity;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.StudentAnswers;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.VersionQuestions;
import com.erg.ergspringboot.lms.internal.attempt.AttemptActivity;
import com.erg.ergspringboot.lms.internal.attempt.AttemptActivityStore;
import com.erg.ergspringboot.lms.internal.core.LmsAttemptService;
import com.erg.ergspringboot.lms.internal.quiz.runtime.QuizAttemptGradingService;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.AttemptAnswer;
import com.erg.ergspringboot.lms.persistence.AttemptRepository;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Teacher reads of the live progress page. Each one first passes the same assignment scope check as the progress
 * query and the {@code progress:} topic ({@link LmsAssignmentAccessPolicy#readableAssignment}); the controller adds the
 * same permission ({@code LmsAssignmentProgressRead}). Answer keys leave the server only through here.
 */
@Service
// Without a tenant-aware transaction the tenant GUC is never set and RLS hides every row from the runtime role.
@Transactional(value = "postgresTransactionManager", readOnly = true)
public class LmsLiveProgressOperations {

    private final AttemptRepository attempts;
    private final LmsAssignmentAccessPolicy policy;
    private final QuizAttemptGradingService grading;
    private final AttemptActivityStore activity;
    private final LmsAttemptService service;

    public LmsLiveProgressOperations(AttemptRepository attempts, LmsAssignmentAccessPolicy policy,
                                     QuizAttemptGradingService grading, AttemptActivityStore activity,
                                     LmsAttemptService service) {
        this.attempts = attempts;
        this.policy = policy;
        this.grading = grading;
        this.activity = activity;
        this.service = service;
    }

    /** Questions with keys in package order, plus every student's latest answers: the client grades per part. */
    public LiveProgressQuestions questions(String assignmentId, UserAccessContext access) {
        policy.readableAssignment(access.tenantId(), assignmentId, access);
        List<Attempt> latest = latestAttempts(access.tenantId(), assignmentId);
        Set<String> versionIds = new LinkedHashSet<>();
        List<StudentAnswers> answers = new ArrayList<>();
        for (Attempt attempt : latest) {
            if (attempt.getQuizVersionId() != null) versionIds.add(attempt.getQuizVersionId());
            answers.add(new StudentAnswers(attempt.getStudentId(), attempt.getId(), attempt.getQuizVersionId(),
                    attempt.getStatus(), answersOf(attempt)));
        }
        List<VersionQuestions> versions = new ArrayList<>();
        for (String versionId : versionIds) versions.add(new VersionQuestions(versionId, digest(versionId)));
        return new LiveProgressQuestions(versions, answers);
    }

    /**
     * One student's attempt (the latest, or {@code attemptId} from the attempt log) with its activity log, answers
     * and the questions of its version; 404 when the student has not started or the attempt is not theirs.
     */
    public StudentActivity student(String assignmentId, String studentId, String attemptId, UserAccessContext access) {
        String tenant = access.tenantId();
        Assignment assignment = policy.readableAssignment(tenant, assignmentId, access);
        List<Attempt> latest = latestAttempts(tenant, assignmentId);
        Attempt current = latest.stream().filter(found -> studentId.equals(found.getStudentId())).findFirst().orElse(null);
        Attempt attempt = attemptId == null || attemptId.isBlank() ? current
                : attempts.findByTenantIdAndId(tenant, attemptId)
                        .filter(found -> assignmentId.equals(found.getAssignmentId()) && studentId.equals(found.getStudentId()))
                        .orElse(null);
        if (attempt == null) throw new ResourceNotFoundException("attempt not found");
        AttemptActivity stored = activity.withLog(access.tenantId(), attempt.getId()).orElse(null);
        List<AttemptActivityEntry> log = new ArrayList<>();
        if (stored != null) {
            for (Map<String, Object> entry : stored.log()) log.add(entry(entry));
        }
        // The running attempt holds the slot; otherwise the latest hand-in shows whether the one attempt is used up.
        boolean canGrantRetake = assignment.isTesting() && current != null
                && LmsStatePolicy.attemptIsCompleted(current.getStatus())
                && service.limitReached(tenant, assignmentId, current.getQuizId(), studentId, assignment.effectiveAttemptLimit());
        return new StudentActivity(attempt.getStudentId(), attempt.getId(), attempt.getStatus(),
                text(attempt.getStartedAt()), text(attempt.getSubmittedAt()),
                stored == null ? 0 : stored.opens(), stored == null ? 0 : stored.tabLeaves(),
                stored == null ? 0 : stored.awayMs(), stored == null ? null : text(stored.lastOpenedAt()),
                stored == null ? null : text(stored.lastClosedAt()), stored == null ? null : text(stored.hiddenSince()),
                log, attempt.getQuizVersionId(), answersOf(attempt), digest(attempt.getQuizVersionId()),
                stored == null ? Map.of() : stored.questionMs(Instant.now()), stored == null ? null : stored.device(),
                canGrantRetake, stored == null ? null : stored.integrity());
    }

    private List<QuestionDigest> digest(String versionId) {
        if (versionId == null) return List.of();
        List<QuizVersionQuestion> questions = grading.versionQuestions(versionId);
        List<QuestionDigest> digest = new ArrayList<>(questions.size());
        for (int i = 0; i < questions.size(); i++) {
            QuizVersionQuestion q = questions.get(i);
            digest.add(new QuestionDigest(i + 1, q.getRuntimeQuestionId(), q.getKind(), q.getGradingPolicy(),
                    q.getPoints(), q.getBody(), q.getAnswerKey()));
        }
        return digest;
    }

    /** Same set as the live snapshot: every running attempt, plus the latest hand-in of every other student. */
    private List<Attempt> latestAttempts(String tenantId, String assignmentId) {
        Map<String, Attempt> byStudent = new LinkedHashMap<>();
        for (Attempt attempt : attempts.findInProgressByAssignment(tenantId, assignmentId)) {
            byStudent.putIfAbsent(attempt.getStudentId(), attempt);
        }
        for (Attempt attempt : attempts.findLatestHandedInByAssignment(tenantId, assignmentId,
                LmsStatePolicy.completedAttemptStates())) {
            byStudent.putIfAbsent(attempt.getStudentId(), attempt);
        }
        return List.copyOf(byStudent.values());
    }

    private static Map<String, Object> answersOf(Attempt attempt) {
        Map<String, Object> answers = new LinkedHashMap<>();
        Map<String, AttemptAnswer> stored = attempt.getAnswers() == null ? Map.of() : attempt.getAnswers();
        stored.forEach((id, answer) -> {
            if (answer != null && answer.getAnswer() != null) answers.put(id, answer.getAnswer());
        });
        return answers;
    }

    private static AttemptActivityEntry entry(Map<String, Object> raw) {
        return new AttemptActivityEntry(string(raw.get("t")), string(raw.get("at")),
                raw.get("q") instanceof Number n ? n.intValue() : null, string(raw.get("m")),
                raw.get("ms") instanceof Number n ? n.longValue() : null, string(raw.get("d")));
    }

    private static String string(Object value) {
        return value == null ? null : value.toString();
    }

    private static String text(Instant value) {
        return value == null ? null : value.toString();
    }

    private static String text(OffsetDateTime value) {
        return value == null ? null : value.toInstant().toString();
    }
}
