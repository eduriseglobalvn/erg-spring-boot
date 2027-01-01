package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.request.quiz.AssignmentRequests.CreateAssignmentRequest;
import com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateAssignmentRequest;
import com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateRecipientsRequest;
import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.AssignmentResourceResponse;
import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.CreateAssignmentResponse;
import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.ReassignPreview;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.LmsAssignmentCreated;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.AssignmentRecipient;
import com.erg.ergspringboot.lms.persistence.AssignmentResource;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersion;
import com.erg.ergspringboot.platform.realtime.RealtimeHub;
import com.erg.ergspringboot.platform.security.AuthenticatedTenant;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.sync.LmsSyncOperationService;
import com.erg.ergspringboot.lms.persistence.AssignmentRecipientRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentRepository;
import com.erg.ergspringboot.lms.internal.attempt.AttemptRealtimeChannel;
import com.erg.ergspringboot.lms.persistence.AttemptExpiryRepository;
import com.erg.ergspringboot.lms.persistence.AttemptRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentResourceRepository;
import com.erg.ergspringboot.lms.persistence.StudentGroup;
import com.erg.ergspringboot.lms.persistence.StudentGroupMemberRepository;
import com.erg.ergspringboot.lms.persistence.StudentGroupRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * LMS distribution writes (spec §4.8). An assignment fans one or more quizzes to a recipient set. The
 * recipient mode (class / group / students) is resolved server-side into a flat {@code assignment_recipients}
 * row per student, and each quiz is pinned to its active published version at assign time so a later
 * republish never changes what an in-flight cohort sees. Create is idempotent on {@code X-Idempotency-Key}.
 *
 * <p>Transition contract (Phase 4): new assignments also fill the legacy {@code academic_class_id}/{@code quiz_id}
 * columns (primary class + first quiz) so the ~10 legacy read projections that still join
 * {@code Student ON academic_class_id} keep returning while they are migrated to the recipient table.
 */
@Service
@Transactional(value = "postgresTransactionManager")
public class LmsAssignmentCommandService {

    private static final String STATUS_ACTIVE = "active";
    private static final int MAX_COPIES = 20;
    private static final String STUDENT_DASHBOARD = "studentDashboard";
    // each scope is one shared-generation bump: past this a tenant-wide drop of the 30 s dashboard cache is cheaper
    private static final int MAX_SCOPED_DASHBOARD_EVICTIONS = 200;
    private final AssignmentRepository assignmentRepository;
    private final AssignmentResourceRepository resourceRepository;
    private final AssignmentRecipientRepository recipientRepository;
    private final AssignmentRecipientResolver recipients;
    private final QuizVersionRepository quizVersionRepository;
    private final LmsReadCacheInvalidator caches;
    private final LmsAssignmentAccessPolicy policy;
    private final LmsSyncOperationService sync;
    private final ApplicationEventPublisher events;
    private AssignmentRecipientLogins recipientLogins;
    private AttemptRepository attemptRepository;
    private AttemptExpiryRepository attemptExpiry;
    private StudentGroupRepository studentGroupRepository;
    private AttemptRealtimeChannel attemptDeadlines;
    private AssignmentReassignNaming naming;
    private RealtimeHub realtime;

    @Autowired
    public LmsAssignmentCommandService(
            AssignmentRepository assignmentRepository,
            AssignmentResourceRepository resourceRepository,
            AssignmentRecipientRepository recipientRepository,
            StudentGroupMemberRepository studentGroupMemberRepository,
            StudentRepository studentRepository,
            QuizVersionRepository quizVersionRepository,
            LmsReadCacheInvalidator caches,
            LmsAssignmentAccessPolicy policy,
            ObjectProvider<LmsSyncOperationService> sync,
            ApplicationEventPublisher events
    ) {
        this(assignmentRepository, resourceRepository, recipientRepository,
                studentGroupMemberRepository, studentRepository, quizVersionRepository, caches, policy,
                sync == null ? null : sync.getIfAvailable(), events);
    }

    /** Explicit wiring; {@code sync} is optional (null disables durable idempotency receipts). */
    public LmsAssignmentCommandService(
            AssignmentRepository assignmentRepository,
            AssignmentResourceRepository resourceRepository,
            AssignmentRecipientRepository recipientRepository,
            StudentGroupMemberRepository studentGroupMemberRepository,
            StudentRepository studentRepository,
            QuizVersionRepository quizVersionRepository,
            LmsReadCacheInvalidator caches,
            LmsAssignmentAccessPolicy policy,
            LmsSyncOperationService sync,
            ApplicationEventPublisher events
    ) {
        this.assignmentRepository = assignmentRepository;
        this.resourceRepository = resourceRepository;
        this.recipientRepository = recipientRepository;
        this.recipients = new AssignmentRecipientResolver(studentRepository, studentGroupMemberRepository);
        this.quizVersionRepository = quizVersionRepository;
        this.caches = caches;
        this.policy = policy;
        this.sync = sync;
        this.events = events;
    }

    @Autowired(required = false)
    public void setAttemptRepository(AttemptRepository attemptRepository) {
        this.attemptRepository = attemptRepository;
    }

    /** Optional: ends running attempts with their assignment; absent in slim test contexts. */
    @Autowired(required = false)
    public void setAttemptExpiry(AttemptExpiryRepository attemptExpiry) {
        this.attemptExpiry = attemptExpiry;
    }

    @Autowired(required = false)
    public void setStudentGroupRepository(StudentGroupRepository studentGroupRepository) {
        this.studentGroupRepository = studentGroupRepository;
    }

    /** Optional: without it every assignment write drops the tenant's student dashboards, as before. */
    /** Optional: pushes a changed deadline to running attempts; absent in slim test contexts. */
    @Autowired(required = false)
    public void setAttemptDeadlines(AttemptRealtimeChannel attemptDeadlines) {
        this.attemptDeadlines = attemptDeadlines;
    }

    /** Optional: kind default from the quiz and re-assign numbering; absent in slim test contexts. */
    @Autowired(required = false)
    void setNaming(AssignmentReassignNaming naming) {
        this.naming = naming;
    }

    @Autowired(required = false)
    public void setRecipientLogins(AssignmentRecipientLogins recipientLogins) {
        this.recipientLogins = recipientLogins;
    }

    /** Optional: nudges each recipient's open tabs to refetch (BUG-015); absent in slim test contexts. */
    @Autowired(required = false)
    public void setRealtime(RealtimeHub realtime) {
        this.realtime = realtime;
    }

    /** Read-only: how a create of {@code quizId} for {@code classId} would be numbered now (re-assign notice). */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public ReassignPreview reassignPreview(UserAccessContext access, String classId, String quizId, String title) {
        String tenantId = AuthenticatedTenant.require(access.tenantId());
        if (blankToNull(classId) == null || blankToNull(quizId) == null) throw new BadRequestException("classId and quizId are required");
        policy.ensureClassScope(tenantId, classId.trim(), access);
        return naming == null ? new ReassignPreview(0, null, null) : naming.preview(tenantId, classId.trim(), quizId.trim(), title);
    }

    public CreateAssignmentResponse create(UserAccessContext access, String idempotencyKey, CreateAssignmentRequest request) {
        String tenantId = AuthenticatedTenant.require(access.tenantId());
        String userId = access.userId();
        if (request == null || request.quizIds() == null || request.quizIds().isEmpty()) {
            throw new BadRequestException("at least one quizId is required");
        }
        String key = blankToNull(idempotencyKey);
        LmsSyncOperationService.Receipt receipt = sync == null || key == null ? null
                : sync.reserve(tenantId, userId, key, key, "lms.assignment", key, request, null).orElse(null);
        if (receipt != null && receipt.replayed()) return sync.result(receipt, CreateAssignmentResponse.class);
        if (key != null) {
            Assignment existing = assignmentRepository.findByTenantIdAndIdempotencyKey(tenantId, key).orElse(null);
            if (existing != null) {
                policy.ensureManagedScope(existing, access);
                CreateAssignmentResponse replay = describe(existing);
                if (receipt != null) sync.complete(receipt, replay, existing.getRecordVersion() == null ? 0L : existing.getRecordVersion());
                return replay;
            }
        }

        ensureWindow(request.startAt(), request.dueAt());
        if (request.dueAt() != null && !request.dueAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC))) {
            throw new BadRequestException("Hạn nộp đã qua. Hãy chọn hạn nộp trong tương lai.");
        }
        String mode = this.recipients.normalizeMode(request.recipientMode());
        if (blankToNull(request.classId()) != null) policy.ensureClassScope(tenantId, request.classId().trim(), access);
        List<Student> recipients = this.recipients.resolveRecipients(tenantId, mode, request.classId(), request.groupId(), request.studentIds());
        if (recipients.isEmpty()) {
            throw new BadRequestException("assignment resolved to zero recipients");
        }
        ensureRecipientScope(tenantId, mode, request.groupId(), recipients, access);
        String primaryClassId = this.recipients.primaryClassId(mode, request.classId(), recipients);
        int copies = request.copies() == null ? 1 : request.copies();
        if (copies < 1 || copies > MAX_COPIES) throw new BadRequestException("copies must be between 1 and " + MAX_COPIES);
        // Every ticked package is its own assignment (BUG-059): one assignment carries one quiz, students only see quizId.
        List<String> quizIds = new ArrayList<>(new LinkedHashSet<>(request.quizIds()));

        CreateAssignmentResponse result = null;
        Assignment first = null;
        int created = 0;
        for (String quizId : quizIds) {
            String kind = blankToNull(request.kind()) != null ? Assignment.kindOf(request.kind())
                    : naming != null ? naming.quizKind(tenantId, quizId) : Assignment.KIND_TRAINING;
            List<Assignment> batch = new ArrayList<>();
            for (int copy = 1; copy <= copies; copy++) {
                Assignment assignment = new Assignment();
                assignment.setTenantId(tenantId);
                assignment.setTitle(blankToNull(request.title()));
                assignment.setAcademicClassId(primaryClassId);
                assignment.setQuizId(quizId);
                assignment.setStudentIds(recipients.stream().map(Student::getId).toList());
                assignment.setRecipientMode(mode);
                assignment.setStartAt(request.startAt());
                assignment.setDueAt(request.dueAt());
                assignment.setAttemptLimit(request.attemptLimit());
                assignment.setKind(kind);
                assignment.setMaxDurationMinutes(request.maxDurationMinutes());
                assignment.setOfflineAllowed(Boolean.TRUE.equals(request.offlineAllowed()));
                assignment.setTeacherNote(blankToNull(request.teacherNote()));
                assignment.setStatus(STATUS_ACTIVE);
                assignment.setAssignedBy(userId);
                // The key is unique per tenant: the first assignment carries it (a replay finds that one), the others derive from it.
                created++;
                assignment.setIdempotencyKey(key == null || created == 1 ? key : key + "#" + created);
                assignment.setRecipientCount(recipients.size());
                batch.add(assignment);
            }
            // Named after the previous package's batch is saved, so two packages of one topic number (2) after the first.
            if (naming != null) naming.number(batch);
            for (Assignment assignment : batch) {
                Assignment saved = assignmentRepository.save(assignment);
                List<AssignmentResource> resources = persistResources(tenantId, saved.getId(), List.of(quizId), userId);
                persistRecipients(tenantId, saved.getId(), primaryClassId, mode, recipients);
                events.publishEvent(new LmsAssignmentCreated("assignment-created:" + saved.getId(), tenantId, saved.getId(),
                        userId, OffsetDateTime.now(ZoneOffset.UTC)));
                if (result == null) {
                    first = saved;
                    result = new CreateAssignmentResponse(saved.getId(), recipients.size(), toResourceResponses(resources));
                }
            }
        }
        evictAssignmentReads(tenantId, loginsOf(recipients));
        if (receipt != null) sync.complete(receipt, result, first.getRecordVersion() == null ? 0L : first.getRecordVersion());
        return result;
    }

    public CreateAssignmentResponse updateRecipients(UserAccessContext access, String assignmentId, UpdateRecipientsRequest request) {
        String tenantId = AuthenticatedTenant.require(access.tenantId());
        Assignment assignment = requireAssignment(tenantId, assignmentId);
        policy.ensureManagedScope(assignment, access);
        String mode = this.recipients.normalizeMode(request == null ? null : request.recipientMode());
        if (request != null && blankToNull(request.classId()) != null) policy.ensureClassScope(tenantId, request.classId().trim(), access);
        List<Student> recipients = this.recipients.resolveRecipients(
                tenantId, mode,
                request == null ? null : request.classId(),
                request == null ? null : request.groupId(),
                request == null ? null : request.studentIds());
        if (recipients.isEmpty()) {
            throw new BadRequestException("assignment resolved to zero recipients");
        }
        ensureRecipientScope(tenantId, mode, request == null ? null : request.groupId(), recipients, access);
        List<String> before = recipientLogins(tenantId, assignmentId);
        recipientRepository.deleteByAssignmentId(assignmentId);
        String primaryClassId = this.recipients.primaryClassId(mode, request == null ? null : request.classId(), recipients);
        persistRecipients(tenantId, assignmentId, primaryClassId, mode, recipients);

        assignment.setRecipientMode(mode);
        assignment.setAcademicClassId(primaryClassId);
        assignment.setStudentIds(recipients.stream().map(Student::getId).toList());
        assignment.setRecipientCount(recipients.size());
        assignmentRepository.save(assignment);
        List<String> after = loginsOf(recipients);
        evictAssignmentReads(tenantId, before == null ? null : java.util.stream.Stream.concat(before.stream(), after.stream()).toList());
        return describe(assignment);
    }

    public void updateAssignment(UserAccessContext access, String assignmentId, UpdateAssignmentRequest request) {
        String tenantId = AuthenticatedTenant.require(access.tenantId());
        Assignment assignment = requireAssignment(tenantId, assignmentId);
        policy.ensureManagedScope(assignment, access);
        if (request == null) {
            return;
        }
        Integer minutes = request.maxDurationMinutes();
        if (minutes != null && (minutes < 0 || minutes > 240)) {
            throw new BadRequestException("Thời gian làm bài phải từ 0 đến 240 phút.");
        }
        boolean endNow = Boolean.TRUE.equals(request.endNow());
        // Whole milliseconds: the column rounds finer ones, and the attempts must carry exactly this moment.
        OffsetDateTime dueAt = endNow ? OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS) : request.dueAt();
        if (request.startAt() != null || dueAt != null) {
            ensureWindow(request.startAt() != null ? request.startAt() : assignment.getStartAt(),
                    dueAt != null ? dueAt : assignment.getDueAt());
        }
        if (request.title() != null) {
            assignment.setTitle(blankToNull(request.title()));
        }
        if (request.startAt() != null) {
            assignment.setStartAt(request.startAt());
        }
        if (dueAt != null) {
            assignment.setDueAt(dueAt);
        }
        if (request.attemptLimit() != null) {
            assignment.setAttemptLimit(request.attemptLimit());
        }
        if (request.maxDurationMinutes() != null) {
            assignment.setMaxDurationMinutes(request.maxDurationMinutes());
        }
        if (blankToNull(request.kind()) != null) {
            assignment.setKind(Assignment.kindOf(request.kind()));
        }
        if (request.offlineAllowed() != null) {
            assignment.setOfflineAllowed(request.offlineAllowed());
        }
        if (request.teacherNote() != null) {
            assignment.setTeacherNote(blankToNull(request.teacherNote()));
        }
        if (blankToNull(request.status()) != null) {
            assignment.setStatus(LmsStatePolicy.assignmentState(request.status()));
        }
        assignmentRepository.save(assignment);
        if (endNow && attemptExpiry != null) {
            // Students online hand in themselves on the pushed deadline; the expiry sweep collects the rest.
            attemptExpiry.endRunningAttempts(tenantId, assignmentId, dueAt.toString());
        }
        evictAssignmentReads(tenantId, recipientLogins(tenantId, assignmentId));
        if (attemptDeadlines != null && (dueAt != null || request.maxDurationMinutes() != null)) {
            attemptDeadlines.timingChanged(tenantId, assignment);
        }
    }

    /** An assignment that opens at or after its due time can never be done. */
    private static void ensureWindow(OffsetDateTime startAt, OffsetDateTime dueAt) {
        if (startAt != null && dueAt != null && !startAt.isBefore(dueAt)) {
            throw new BadRequestException("Giờ mở bài phải trước hạn nộp.");
        }
    }

    public void delete(UserAccessContext access, String assignmentId) {
        delete(access, assignmentId, false);
    }

    /** purgeResults: the teacher takes the assignment back from everyone and drops the results handed in so far. */
    public void delete(UserAccessContext access, String assignmentId, boolean purgeResults) {
        String tenantId = AuthenticatedTenant.require(access.tenantId());
        Assignment assignment = requireAssignment(tenantId, assignmentId);
        policy.ensureManagedScope(assignment, access);
        // lms_attempts references the assignment: answer 409 up front instead of a late integrity error.
        if (attemptRepository != null && attemptRepository.existsByTenantIdAndAssignmentId(tenantId, assignmentId)) {
            if (!purgeResults) throw new AssignmentHasAttemptsException();
            attemptRepository.deleteAllOfAssignment(tenantId, assignmentId);
        }
        List<String> logins = recipientLogins(tenantId, assignmentId);
        recipientRepository.deleteByAssignmentId(assignmentId);
        resourceRepository.deleteByAssignmentId(assignmentId);
        assignmentRepository.delete(assignment);
        evictAssignmentReads(tenantId, logins);
    }

    /**
     * studentDashboard is keyed per student login, so an assignment write drops only its recipients' dashboards; the other
     * assignment read caches stay tenant-wide. A null (unknown) or large audience falls back to the whole tenant's dashboards.
     */
    private void evictAssignmentReads(String tenantId, java.util.Collection<String> studentLogins) {
        boolean scoped = studentLogins != null && studentLogins.size() <= MAX_SCOPED_DASHBOARD_EVICTIONS;
        caches.evictAfterCommit(tenantId, scoped
                ? LmsReadCacheInvalidator.ASSIGNMENT_READ_CACHES.stream().filter(name -> !STUDENT_DASHBOARD.equals(name)).toList()
                : LmsReadCacheInvalidator.ASSIGNMENT_READ_CACHES);
        if (scoped && !studentLogins.isEmpty()) {
            caches.evictScopesAfterCommit(tenantId, Map.of(STUDENT_DASHBOARD, studentLogins.stream().distinct().toList()));
        }
        if (realtime != null && studentLogins != null) {
            studentLogins.stream().distinct().forEach(login ->
                    realtime.publishAfterCommit(StudentRealtimeChannel.PREFIX + ":" + login, "assignments", Map.of()));
        }
    }

    private static List<String> loginsOf(List<Student> students) {
        return students.stream().map(Student::getAuthUserId).filter(login -> login != null && !login.isBlank()).toList();
    }

    /** Logins of the assignment's current recipients; null when unknown (no recipient rows, too many, or no lookup). */
    private List<String> recipientLogins(String tenantId, String assignmentId) {
        if (recipientLogins == null) return null;
        List<String> logins = recipientLogins.findLogins(assignmentId, PageRequest.of(0, MAX_SCOPED_DASHBOARD_EVICTIONS + 1));
        if (logins.size() > MAX_SCOPED_DASHBOARD_EVICTIONS) return null;
        // No login among them: either recipients without accounts (nothing to evict) or a legacy assignment without rows.
        return logins.isEmpty() && !recipientRepository.existsByTenantIdAndAssignmentId(tenantId, assignmentId) ? null : logins;
    }

    /**
     * Every recipient must sit in a class: an assignment always belongs to a class. The caller must manage each of those
     * classes, except for a whole group the caller owns or whose class the caller manages (BUG-033: a cross-class group).
     */
    private void ensureRecipientScope(String tenantId, String mode, String groupId, List<Student> recipients, UserAccessContext access) {
        boolean groupScope = "group".equals(mode) && managesGroup(tenantId, groupId, access);
        Set<String> checked = new LinkedHashSet<>();
        for (Student student : recipients) {
            String classId = blankToNull(student.getAcademicClassId());
            if (classId == null) {
                throw new BadRequestException("Học sinh chưa được xếp lớp nên chưa thể nhận bài tập");
            }
            if (!groupScope && checked.add(classId)) {
                policy.ensureClassScope(tenantId, classId, access);
            }
        }
    }

    /** Same visibility rule as the group list (LmsStudentGroupReadUseCase): owner, or scope over the group's class. */
    private boolean managesGroup(String tenantId, String groupId, UserAccessContext access) {
        if (studentGroupRepository == null || blankToNull(groupId) == null) return false;
        StudentGroup group = studentGroupRepository.findByIdAndTenantId(groupId.trim(), tenantId).orElse(null);
        if (group == null) return false;
        if (access.userId() != null && access.userId().equals(group.getOwnerUserId())) return true;
        return blankToNull(group.getClassId()) != null && policy.managesClass(tenantId, group.getClassId().trim(), access);
    }

    private List<AssignmentResource> persistResources(String tenantId, String assignmentId, List<String> quizIds, String userId) {
        List<AssignmentResource> resources = new ArrayList<>();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<String> distinctQuizIds = new ArrayList<>(new LinkedHashSet<>(quizIds));
        // A quiz a teacher built for their own classes is theirs alone to assign.
        if (quizVersionRepository.countTeacherQuizzesNotOwnedBy(tenantId, distinctQuizIds, userId) > 0) {
            throw new com.erg.ergspringboot.exception.ForbiddenException("Bài này do giáo viên khác tạo, bạn không giao được.");
        }
        Map<String, QuizVersion> activeVersions = quizVersionRepository
                .findByQuizIdInAndTenantIdAndIsActiveTrue(distinctQuizIds, tenantId)
                .stream()
                .collect(java.util.stream.Collectors.toMap(QuizVersion::getQuizId, value -> value, (left, right) -> left));
        int order = 0;
        for (String quizId : distinctQuizIds) {
            QuizVersion active = activeVersions.get(quizId);
            if (active == null) {
                throw new BadRequestException("quiz " + quizId + " has no published version to assign");
            }
            AssignmentResource resource = new AssignmentResource();
            resource.setAssignmentId(assignmentId);
            resource.setQuizId(quizId);
            resource.setTenantId(tenantId);
            resource.setQuizVersionId(active.getId());
            resource.setQuizVersionLabel(active.getVersionLabel());
            resource.setOrderIndex(order++);
            resource.setCreatedAt(now);
            resources.add(resource);
        }
        return resources.isEmpty() ? List.of() : resourceRepository.saveAll(resources);
    }

    private void persistRecipients(String tenantId, String assignmentId, String classId, String mode, List<Student> recipients) {
        List<AssignmentRecipient> rows = new ArrayList<>(recipients.size());
        for (Student student : recipients) {
            AssignmentRecipient recipient = new AssignmentRecipient();
            recipient.setAssignmentId(assignmentId);
            recipient.setTenantId(tenantId);
            recipient.setStudentId(student.getId());
            recipient.setStudentUserId(student.getAuthUserId());
            recipient.setClassId(student.getAcademicClassId() == null ? classId : student.getAcademicClassId());
            recipient.setSourceMode(mode);
            rows.add(recipient);
        }
        if (!rows.isEmpty()) recipientRepository.saveAll(rows);
    }

    private CreateAssignmentResponse describe(Assignment assignment) {
        List<AssignmentResourceResponse> resources = toResourceResponses(
                resourceRepository.findByAssignmentIdOrderByOrderIndexAsc(assignment.getId()));
        int recipientCount = assignment.getRecipientCount() == null
                ? (int) recipientRepository.countByAssignmentId(assignment.getId())
                : assignment.getRecipientCount();
        return new CreateAssignmentResponse(assignment.getId(), recipientCount, resources);
    }

    private List<AssignmentResourceResponse> toResourceResponses(List<AssignmentResource> resources) {
        return resources.stream()
                .map(resource -> new AssignmentResourceResponse(
                        resource.getQuizId(), resource.getQuizVersionId(), resource.getQuizVersionLabel()))
                .toList();
    }

    private Assignment requireAssignment(String tenantId, String assignmentId) {
        Assignment assignment = assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new ResourceNotFoundException("assignment not found"));
        if (!tenantId.equals(assignment.getTenantId())) {
            throw new ResourceNotFoundException("assignment not found");
        }
        return assignment;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
