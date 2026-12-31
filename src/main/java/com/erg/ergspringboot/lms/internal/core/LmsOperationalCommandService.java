package com.erg.ergspringboot.lms.internal.core;

import static com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.*;
import static com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.*;

import static com.erg.ergspringboot.lms.internal.core.LmsOperationalResponseMapper.*;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentEnrollment;
import com.erg.ergspringboot.users.persistence.UserActivity;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.StudentEnrollmentRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owns the write side of the Admin LMS operational directory. The service deliberately
 * derives tenant, actor and school ownership from {@link UserAccessContext}; no request
 * payload can widen the authenticated scope.
 */
@Service
public class LmsOperationalCommandService {
    private static final Set<String> ACTIVE_STATUSES = Set.of("ACTIVE", "INACTIVE", "ARCHIVED", "DRAFT", "ENROLLED");
    /** "Tạm ngưng": kept in the admin list, hidden from teachers, login closed. */
    private static final String INACTIVE = StudentLoginSuspension.INACTIVE;
    /** A student a teacher added: listed in the class, cannot sign in until an academic-office manager approves. */
    public static final String PENDING_APPROVAL = "PENDING_APPROVAL";

    private final ClassroomRepository classrooms;
    private final StudentRepository students;
    private final StudentEnrollmentRepository enrollments;
    private final EducationUnitRepository schools;
    private final UserActivityRepository activities;
    private final UserRepository users;
    private final LmsOperationalScopeGuard guard;
    private final StudentAccountProvisioner accounts;
    private final LmsReadCacheInvalidator caches;
    private final ClassAssignmentBackfill assignmentBackfill;
    private final StudentIdentity identity;
    private StudentLoginSuspension suspension;

    public LmsOperationalCommandService(
            ClassroomRepository classrooms,
            StudentRepository students,
            StudentEnrollmentRepository enrollments,
            EducationUnitRepository schools,
            UserActivityRepository activities,
            UserRepository users) {
        this(classrooms, students, enrollments, schools, activities, users, null,
                new LmsReadCacheInvalidator(new NoOpCacheManager(), (com.erg.ergspringboot.platform.cache.CacheInvalidationService) null),
                null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    LmsOperationalCommandService(
            ClassroomRepository classrooms,
            StudentRepository students,
            StudentEnrollmentRepository enrollments,
            EducationUnitRepository schools,
            UserActivityRepository activities,
            UserRepository users,
            StudentAccountProvisioner accounts,
            LmsReadCacheInvalidator caches,
            ClassAssignmentBackfill assignmentBackfill) {
        this.assignmentBackfill = assignmentBackfill;
        this.accounts = accounts;
        this.caches = caches;
        this.users = users;
        this.classrooms = classrooms;
        this.students = students;
        this.enrollments = enrollments;
        this.schools = schools;
        this.activities = activities;
        this.guard = new LmsOperationalScopeGuard(classrooms, students, schools);
        this.identity = new StudentIdentity(students);
    }

    @org.springframework.beans.factory.annotation.Autowired
    void setStudentLoginSuspension(StudentLoginSuspension suspension) {
        this.suspension = suspension;
    }

    @Transactional
    public ClassResponse createClass(String schoolId, CreateClassRequest request, UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        guard.school(access, schoolId);
        Classroom saved = insertClass(schoolId, request, access);
        evictSchool(access.tenantId(), schoolId);
        return classResponse(saved);
    }

    /** Creates and audits one class; the caller has checked the school scope and evicts the caches. */
    private Classroom insertClass(String schoolId, CreateClassRequest request, UserAccessContext access) {
        String name = required(request.name(), "Class name");
        String year = trim(request.academicYear());
        if (classrooms.existsByTenantIdAndSchoolIdAndNameIgnoreCaseAndAcademicYear(
                access.tenantId(), schoolId, name, year)) {
            throw new ConflictException("A class with the same name already exists in this academic year: " + name);
        }
        Classroom classroom = new Classroom();
        classroom.setId(IdGenerator.newId());
        classroom.setTenantId(access.tenantId());
        classroom.setSchoolId(schoolId);
        classroom.setName(name);
        classroom.setGrade(trim(request.grade()));
        classroom.setAcademicYear(year);
        classroom.setHomeroomTeacherId(trim(request.homeroomTeacherId()));
        classroom.setStatus(status(request.status(), "ACTIVE"));
        Classroom saved = classrooms.save(classroom);
        audit(access, "LMS_CLASS_CREATED", saved.getId(), Map.of("schoolId", schoolId));
        return saved;
    }

    @Transactional
    public ClassResponse updateClass(String schoolId, String classId, UpdateClassRequest request,
                                     UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        Classroom classroom = guard.classroom(access, classId);
        if (!schoolId.equals(classroom.getSchoolId())) throw new ResourceNotFoundException("Class not found.");
        assertVersion(request.version(), classroom.getRecordVersion(), "Class");
        String nextName = request.name() == null ? classroom.getName() : required(request.name(), "Class name");
        String nextYear = request.academicYear() == null ? classroom.getAcademicYear() : trim(request.academicYear());
        if ((!Objects.equals(normalize(nextName), normalize(classroom.getName()))
                || !Objects.equals(normalize(nextYear), normalize(classroom.getAcademicYear())))
                && classrooms.existsByTenantIdAndSchoolIdAndNameIgnoreCaseAndAcademicYear(
                        access.tenantId(), schoolId, nextName, nextYear)) {
            throw new ConflictException("A class with the same name already exists in this academic year.");
        }
        classroom.setName(nextName);
        if (request.grade() != null) classroom.setGrade(trim(request.grade()));
        if (request.academicYear() != null) classroom.setAcademicYear(nextYear);
        if (request.homeroomTeacherId() != null) classroom.setHomeroomTeacherId(trim(request.homeroomTeacherId()));
        if (request.status() != null) classroom.setStatus(status(request.status(), classroom.getStatus()));
        Classroom saved = classrooms.save(classroom);
        audit(access, "LMS_CLASS_UPDATED", saved.getId(), Map.of("schoolId", schoolId));
        evictClasses(access.tenantId(), saved.getId());
        evictSchool(access.tenantId(), schoolId);
        return classResponse(saved);
    }

    @Transactional
    public ClassResponse archiveClass(String schoolId, String classId, Long version, UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        Classroom classroom = guard.classroom(access, classId);
        if (!schoolId.equals(classroom.getSchoolId())) throw new ResourceNotFoundException("Class not found.");
        assertVersion(version, classroom.getRecordVersion(), "Class");
        // An empty class (e.g. a bad import) is removed for good, so the same name can be imported again.
        if (!students.existsByTenantIdAndAcademicClassId(access.tenantId(), classId)) {
            ClassResponse response = classResponse(classroom);
            classrooms.delete(classroom);
            audit(access, "LMS_CLASS_DELETED", classId, Map.of("schoolId", schoolId));
            evictClasses(access.tenantId(), classId);
            evictSchool(access.tenantId(), schoolId);
            return response;
        }
        classroom.setStatus("ARCHIVED");
        Classroom saved = classrooms.save(classroom);
        audit(access, "LMS_CLASS_ARCHIVED", saved.getId(), Map.of("schoolId", schoolId));
        evictClasses(access.tenantId(), saved.getId());
        evictSchool(access.tenantId(), schoolId);
        return classResponse(saved);
    }

    @Transactional
    public StudentResponse createStudent(String schoolId, CreateStudentRequest request, UserAccessContext access) {
        return createStudent(schoolId, request, access, false);
    }

    /** pendingApproval: the caller may add students but not approve them (a teacher), so the student waits for the office. */
    @Transactional
    public StudentResponse createStudent(String schoolId, CreateStudentRequest request, UserAccessContext access,
                                         boolean pendingApproval) {
        guard.assertSchool(access, schoolId);
        guard.school(access, schoolId);
        Student saved = insertStudent(schoolId, request, access, new java.util.HashMap<>(), pendingApproval);
        evictClasses(access.tenantId(), saved.getAcademicClassId());
        evictIdentity(access.tenantId(), saved.getAuthUserId()); // a cached "no student" for this login must go
        evictSchool(access.tenantId(), schoolId);
        return studentResponse(saved);
    }

    /**
     * Creates and audits one student without evicting caches: single create evicts at once, the import once per batch.
     * The caller has already checked the school scope; {@code classes} memoises the class lookups of one request.
     */
    private Student insertStudent(String schoolId, CreateStudentRequest request, UserAccessContext access,
                                  Map<String, Classroom> classes, boolean pendingApproval) {
        String code = trim(request.studentCode());
        boolean generated = code == null;
        if (generated) code = identity.newCode(access.tenantId(), schoolId);
        else if (students.findFirstByTenantIdAndSchoolIdAndStudentCodeIgnoreCase(access.tenantId(), schoolId, code).isPresent()) {
            throw new ConflictException("Student code already exists in this school.");
        }
        Classroom classroom = request.academicClassId() == null || request.academicClassId().isBlank()
                ? null : classes.computeIfAbsent(request.academicClassId(), id -> guard.scopedClass(access, id, schoolId));
        Student student = new Student();
        student.setId(IdGenerator.newId());
        student.setTenantId(access.tenantId());
        student.setSchoolId(schoolId);
        student.setAcademicClassId(classroom == null ? null : classroom.getId());
        applyStudent(student, request);
        linkAuthUser(access, student, request.authUserId());
        provisionAccount(access, schoolId, student, request);
        student.setStudentCode(code);
        student.setFullName(required(request.fullName(), "Student name"));
        student.setStatus(pendingApproval ? PENDING_APPROVAL : status(request.status(), "ENROLLED"));
        if (pendingApproval) setLoginStatus(student.getAuthUserId(), "INACTIVE");
        Student saved = saveNew(student, generated);
        if (assignmentBackfill != null) assignmentBackfill.grantOpenClassAssignments(saved);
        audit(access, "LMS_STUDENT_CREATED", saved.getId(), Map.of("schoolId", schoolId));
        return saved;
    }

    /** Display name of the hidden per-class test student teachers sign in as ("Xem như học sinh"). */
    public static final String PREVIEW_STUDENT_NAME = "Học sinh thử";

    /**
     * Login id of the class's hidden test student, created on first use. {@code reset} archives the current one
     * (its work goes with it) and starts a fresh one. The caller has checked the class scope.
     */
    @Transactional
    public String previewStudentLogin(UserAccessContext access, Classroom classroom, boolean reset) {
        String tenantId = access.tenantId();
        String schoolId = classroom.getSchoolId();
        var current = students.findFirstByTenantIdAndAcademicClassIdAndPreviewTrueAndStatus(tenantId, classroom.getId(), "ENROLLED");
        if (current.isPresent() && !reset) return current.get().getAuthUserId();
        if (accounts == null) throw new BadRequestException("Student account creation is not available.");
        current.ifPresent(old -> {
            old.setStatus("ARCHIVED");
            students.saveAndFlush(old); // before the insert: one live test student per class (unique index)
            setLoginStatus(old.getAuthUserId(), "INACTIVE");
            evictIdentity(tenantId, old.getAuthUserId());
        });
        Student student = new Student();
        student.setId(IdGenerator.newId());
        student.setTenantId(tenantId);
        student.setSchoolId(schoolId);
        student.setAcademicClassId(classroom.getId());
        student.setPreview(true);
        String login = "hs.thu." + student.getId().replace("-", "");
        student.setUsername(login);
        // Nobody signs in with this password: the session is issued to the teacher, so make it unguessable.
        student.setAuthUserId(accounts.provision(access, schoolId, login, null, PREVIEW_STUDENT_NAME, null,
                java.util.UUID.randomUUID() + "-" + java.util.UUID.randomUUID()));
        student.setStudentCode(identity.newCode(tenantId, schoolId));
        student.setFullName(PREVIEW_STUDENT_NAME);
        student.setStatus("ENROLLED");
        Student saved = saveNew(student, true);
        if (assignmentBackfill != null) assignmentBackfill.grantOpenClassAssignments(saved);
        audit(access, "LMS_PREVIEW_STUDENT_CREATED", saved.getId(), Map.of("classId", classroom.getId(), "reset", reset));
        evictClasses(tenantId, classroom.getId());
        evictIdentity(tenantId, saved.getAuthUserId());
        evictSchool(tenantId, schoolId);
        return saved.getAuthUserId();
    }

    @Transactional
    public StudentResponse updateStudent(String schoolId, String studentId, UpdateStudentRequest request,
                                         UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        Student student = guard.student(access, studentId);
        if (!schoolId.equals(student.getSchoolId())) throw new ResourceNotFoundException("Student not found.");
        assertVersion(request.version(), student.getRecordVersion(), "Student");
        String previousLogin = student.getAuthUserId();
        if (request.studentCode() != null && !normalize(request.studentCode()).equals(normalize(student.getStudentCode()))) {
            students.findFirstByTenantIdAndSchoolIdAndStudentCodeIgnoreCase(access.tenantId(), schoolId, request.studentCode().trim())
                    .filter(existing -> !existing.getId().equals(studentId))
                    .ifPresent(existing -> { throw new ConflictException("Student code already exists in this school."); });
            student.setStudentCode(required(request.studentCode(), "Student code"));
        }
        if (request.fullName() != null) student.setFullName(required(request.fullName(), "Student name"));
        String previousClass = student.getAcademicClassId();
        String previousStatus = student.getStatus();
        if (trim(request.academicClassId()) != null && !request.academicClassId().equals(previousClass)) {
            moveToClass(student, request.academicClassId(), access);
        }
        applyStudent(student, request);
        linkAuthUser(access, student, request.authUserId());
        if (PENDING_APPROVAL.equals(student.getStatus())) {
            // Only the approve/reject command takes a student out of the queue.
            if (request.status() != null && !PENDING_APPROVAL.equalsIgnoreCase(request.status().trim())) {
                throw new ConflictException("Student is waiting for approval.");
            }
        } else if (request.status() != null) {
            student.setStatus(status(request.status(), student.getStatus()));
        }
        Student saved = students.save(student);
        if (suspension != null) suspension.statusChanged(access, saved, previousStatus);
        audit(access, "LMS_STUDENT_UPDATED", saved.getId(), Map.of("schoolId", schoolId,
                "previousStatus", String.valueOf(previousStatus), "status", String.valueOf(saved.getStatus())));
        evictClasses(access.tenantId(), previousClass, saved.getAcademicClassId());
        evictIdentity(access.tenantId(), previousLogin, saved.getAuthUserId());
        evictSchool(access.tenantId(), schoolId);
        return studentResponse(saved);
    }

    /** A move keeps the status and closes the enrolment of the class left, so the student is in one class only. */
    private void moveToClass(Student student, String classId, UserAccessContext access) {
        Classroom target = guard.scopedClass(access, classId, student.getSchoolId());
        String status = student.getStatus();
        boolean enrolled = enrollments.leaveOtherClasses(access.tenantId(), student.getId(), target.getId());
        if (enrolled) {
            student.setAcademicClassId(target.getId());
            if (assignmentBackfill != null && !INACTIVE.equalsIgnoreCase(status)) assignmentBackfill.grantOpenClassAssignments(student);
        } else {
            enrollOne(new EnrollStudentRequest(student.getId(), target.getId(), target.getAcademicYear()), null, access,
                    new EnrollmentTouched());
        }
        student.setStatus(status);
    }

    @Transactional
    public StudentResponse archiveStudent(String schoolId, String studentId, Long version, UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        Student student = guard.student(access, studentId);
        if (!schoolId.equals(student.getSchoolId())) throw new ResourceNotFoundException("Student not found.");
        assertVersion(version, student.getRecordVersion(), "Student");
        student.setStatus("ARCHIVED");
        Student saved = students.save(student);
        audit(access, "LMS_STUDENT_ARCHIVED", saved.getId(), Map.of("schoolId", schoolId));
        evictClasses(access.tenantId(), saved.getAcademicClassId());
        evictIdentity(access.tenantId(), saved.getAuthUserId());
        evictSchool(access.tenantId(), schoolId);
        return studentResponse(saved);
    }

    /**
     * Approves (student active, login enabled) or rejects (student archived, login stays disabled) a student
     * waiting for approval. The caller has checked the approver permission.
     */
    @Transactional
    public StudentResponse decidePendingStudent(String schoolId, String studentId, boolean approve, UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        Student student = guard.student(access, studentId);
        if (!schoolId.equals(student.getSchoolId())) throw new ResourceNotFoundException("Student not found.");
        if (!PENDING_APPROVAL.equals(student.getStatus())) throw new ConflictException("Student is not waiting for approval.");
        student.setStatus(approve ? "ACTIVE" : "ARCHIVED"); // the class roster lists "active"
        if (approve) setLoginStatus(student.getAuthUserId(), "ACTIVE");
        Student saved = students.save(student);
        audit(access, approve ? "LMS_STUDENT_APPROVED" : "LMS_STUDENT_REJECTED", saved.getId(), Map.of("schoolId", schoolId));
        evictClasses(access.tenantId(), saved.getAcademicClassId());
        evictIdentity(access.tenantId(), saved.getAuthUserId());
        evictSchool(access.tenantId(), schoolId);
        return studentResponse(saved);
    }

    private void setLoginStatus(String userId, String status) {
        if (userId == null) return;
        users.findById(userId).ifPresent(user -> { user.setStatus(status); users.save(user); });
    }

    @Transactional
    public BulkStudentImportResponse importStudents(String schoolId, BulkStudentImportRequest request,
                                                    String idempotencyKey, UserAccessContext access) {
        return importStudents(schoolId, request, idempotencyKey, access, false);
    }

    @Transactional
    public BulkStudentImportResponse importStudents(String schoolId, BulkStudentImportRequest request,
                                                    String idempotencyKey, UserAccessContext access, boolean pendingApproval) {
        guard.assertSchool(access, schoolId);
        guard.school(access, schoolId);
        String key = normalizeKey(idempotencyKey);
        List<StudentResponse> result = new ArrayList<>();
        List<String> replayedIds = new ArrayList<>();
        java.util.Set<String> createdLogins = new java.util.LinkedHashSet<>();
        Map<String, Classroom> classes = new java.util.HashMap<>();
        // New classes join the same transaction, so a failing row leaves no empty classes behind; rows name them by name.
        if (request.classes() != null) {
            for (CreateClassRequest classRequest : request.classes()) {
                Classroom created = insertClass(schoolId, classRequest, access);
                classes.put(created.getName(), created);
            }
        }
        for (CreateStudentRequest item : request.items()) {
            var existing = identity.forImportRow(access.tenantId(), schoolId, item);
            if (existing.isPresent()) {
                Student student = existing.get();
                if (StudentIdentity.wantsAccount(item) && student.getAuthUserId() == null) {
                    result.add(studentResponse(attachAccount(access, schoolId, student, item)));
                    continue;
                }
                result.add(studentResponse(student));
                replayedIds.add(student.getId());
                continue;
            }
            Student created = insertStudent(schoolId, item, access, classes, pendingApproval);
            result.add(studentResponse(created));
            if (created.getAuthUserId() != null) createdLogins.add(created.getAuthUserId());
        }
        audit(access, "LMS_STUDENT_IMPORT", schoolId, Map.of("requested", request.items().size(), "idempotencyKey", key == null ? "none" : key));
        // One eviction per scope for the whole batch (new students skip the per-row eviction of createStudent).
        evictClasses(access.tenantId(), result.stream().map(StudentResponse::academicClassId).distinct().toArray(String[]::new));
        evictIdentity(access.tenantId(), createdLogins.toArray(String[]::new));
        evictSchool(access.tenantId(), schoolId);
        return new BulkStudentImportResponse(key, request.items().size(), request.items().size() - replayedIds.size(), replayedIds.size(), result, replayedIds);
    }

    @Transactional
    public EnrollmentResponse enroll(EnrollStudentRequest request, String idempotencyKey, UserAccessContext access) {
        EnrollmentTouched touched = new EnrollmentTouched();
        EnrollmentResponse response = enrollOne(request, idempotencyKey, access, touched);
        evictEnrollment(access.tenantId(), touched);
        return response;
    }

    /** What one or more enrolments changed, so the caches are evicted once per scope instead of once per student. */
    private record EnrollmentTouched(Set<String> classIds, Set<String> logins, Set<String> schoolIds) {
        EnrollmentTouched() { this(new java.util.LinkedHashSet<>(), new java.util.LinkedHashSet<>(), new java.util.LinkedHashSet<>()); }
    }

    private void evictEnrollment(String tenantId, EnrollmentTouched touched) {
        evictClasses(tenantId, touched.classIds().toArray(String[]::new)); // the classes left and joined
        evictIdentity(tenantId, touched.logins().toArray(String[]::new)); // the learners now see the new class at once
        touched.schoolIds().forEach(schoolId -> evictSchool(tenantId, schoolId));
    }

    private EnrollmentResponse enrollOne(EnrollStudentRequest request, String idempotencyKey, UserAccessContext access,
                                         EnrollmentTouched touched) {
        String key = normalizeKey(idempotencyKey);
        if (key != null) {
            var replay = enrollments.findByTenantIdAndIdempotencyKey(access.tenantId(), key);
            if (replay.isPresent()) return enrollmentResponse(replay.get(), true);
        }
        Student student = guard.student(access, request.studentId());
        Classroom classroom = guard.scopedClass(access, request.classId(), student.getSchoolId());
        String year = trim(request.academicYear());
        var existing = enrollments.findByTenantIdAndStudentIdAndClassIdAndAcademicYear(
                access.tenantId(), student.getId(), classroom.getId(), year);
        if (existing.isPresent() && "ENROLLED".equals(existing.get().getStatus())) {
            throw new ConflictException("Student is already enrolled in this class.");
        }
        StudentEnrollment enrollment = existing.orElseGet(StudentEnrollment::new);
        enrollment.setId(enrollment.getId() == null ? IdGenerator.newId() : enrollment.getId());
        enrollment.setTenantId(access.tenantId());
        enrollment.setSchoolId(student.getSchoolId());
        enrollment.setStudentId(student.getId());
        enrollment.setClassId(classroom.getId());
        enrollment.setAcademicYear(year);
        enrollment.setStatus("ENROLLED");
        enrollment.setIdempotencyKey(key);
        enrollment.setCreatedBy(access.userId());
        StudentEnrollment saved = enrollments.save(enrollment);
        String previousClassId = student.getAcademicClassId();
        student.setAcademicClassId(classroom.getId());
        boolean suspended = INACTIVE.equalsIgnoreCase(student.getStatus()); // placing a suspended student does not bring them back
        if (!suspended) student.setStatus("ENROLLED");
        students.save(student);
        if (assignmentBackfill != null && !suspended) assignmentBackfill.grantOpenClassAssignments(student);
        audit(access, "LMS_STUDENT_ENROLLED", student.getId(), Map.of("classId", classroom.getId(), "schoolId", student.getSchoolId()));
        if (previousClassId != null) touched.classIds().add(previousClassId);
        touched.classIds().add(classroom.getId());
        if (student.getAuthUserId() != null) touched.logins().add(student.getAuthUserId());
        if (student.getSchoolId() != null) touched.schoolIds().add(student.getSchoolId());
        return enrollmentResponse(saved, false);
    }

    @Transactional
    public BulkEnrollmentResponse bulkEnroll(BulkEnrollRequest request, String idempotencyKey,
                                             UserAccessContext access) {
        String root = normalizeKey(idempotencyKey);
        List<EnrollmentResponse> results = new ArrayList<>();
        int replayed = 0;
        EnrollmentTouched touched = new EnrollmentTouched();
        for (EnrollmentItem item : request.items()) {
            String itemKey = root == null ? null : root + ":" + item.studentId() + ":" + item.classId();
            EnrollmentResponse response = enrollOne(
                    new EnrollStudentRequest(item.studentId(), item.classId(), item.academicYear()), itemKey, access, touched);
            replayed += response.replayed() ? 1 : 0;
            results.add(response);
        }
        evictEnrollment(access.tenantId(), touched);
        return new BulkEnrollmentResponse(root, request.items().size(), request.items().size() - replayed, replayed, results);
    }

    /** PERF-05: writes here stay in one school (guards reject cross-school classes); directory pages span schools. */
    private void evictSchool(String tenantId, String schoolId) {
        caches.evictScopesAfterCommit(tenantId, Map.of(
                "lmsClassesBySchool", List.of(schoolId), "lcmsSchoolOperationsV2", List.of(schoolId)));
        caches.evictAfterCommit(tenantId, List.of("lcmsSchoolDirectoryV2"));
    }

    /** lmsClassWorkspace shows roster, counts and class info per class: a write drops just those classes (null ids ignored). */
    private void evictClasses(String tenantId, String... classIds) {
        caches.evictClassWorkspaces(tenantId, classIds);
    }

    /** lmsStudentIdentity caches login -> student for 60 s: every write of class, school, status, name or login evicts it. */
    private void evictIdentity(String tenantId, String... authUserIds) {
        caches.evictStudentIdentity(tenantId, authUserIds);
    }

    private void assertVersion(Long requested, Long actual, String resource) {
        if (requested == null) {
            throw new BadRequestException(resource + " version is required.");
        }
        if (!Objects.equals(requested, actual == null ? 0L : actual)) {
            throw new ConflictException(resource + " has been updated by another request.");
        }
    }

    /**
     * B2: links the LMS student to its login account so learner flows can resolve Student by authUserId.
     * The account must exist in the caller's tenant and must not already be linked to another student.
     */
    private void linkAuthUser(UserAccessContext access, Student student, String requestedUserId) {
        String authUserId = trim(requestedUserId);
        if (authUserId == null || authUserId.equals(student.getAuthUserId())) return;
        if (users.findByIdAndTenantId(authUserId, access.tenantId()).isEmpty()) {
            throw new BadRequestException("Login account does not exist in this tenant.");
        }
        students.findFirstByTenantIdAndAuthUserId(access.tenantId(), authUserId)
                .filter(existing -> !existing.getId().equals(student.getId()))
                .ifPresent(existing -> { throw new ConflictException("Login account is already linked to another student."); });
        student.setAuthUserId(authUserId);
    }

    private Student attachAccount(UserAccessContext access, String schoolId, Student student, CreateStudentRequest item) {
        if (accounts == null) throw new BadRequestException("Student account creation is not available.");
        var account = accounts.provisionForImport(access, schoolId, item.username(), trim(item.email()),
                student.getFullName(), trim(item.phone()), item.password());
        student.setAuthUserId(account.userId()); student.setUsername(account.login()); // the login actually created
        if (PENDING_APPROVAL.equals(student.getStatus()) || INACTIVE.equals(student.getStatus())) setLoginStatus(account.userId(), INACTIVE);
        Student saved = students.save(student);
        audit(access, "LMS_STUDENT_ACCOUNT_CREATED", saved.getId(), Map.of("schoolId", schoolId));
        evictIdentity(access.tenantId(), saved.getAuthUserId());
        return saved;
    }

    /** Flushes so a unique-code race surfaces here; a Postgres transaction cannot continue after it, so the caller retries. */
    private Student saveNew(Student student, boolean generatedCode) {
        try {
            return students.saveAndFlush(student);
        } catch (DataIntegrityViolationException raced) {
            throw new ConflictException(generatedCode ? "Generated student code collided, please retry the import."
                    : "Student code already exists in this school.");
        }
    }

    private void provisionAccount(UserAccessContext access, String schoolId, Student student, CreateStudentRequest request) {
        if (!StudentIdentity.wantsAccount(request) || student.getAuthUserId() != null) return;
        if (accounts == null) throw new BadRequestException("Student account creation is not available.");
        student.setAuthUserId(accounts.provision(access, schoolId, trim(request.username()), trim(request.email()),
                trim(request.fullName()), trim(request.phone()), request.password()));
    }

    private void applyStudent(Student student, CreateStudentRequest request) {
        student.setEmail(trim(request.email())); student.setUsername(trim(request.username())); student.setGender(trim(request.gender()));
        student.setBirthday(request.birthday()); student.setPhone(trim(request.phone())); student.setAddress(trim(request.address()));
        student.setParentName(trim(request.parentName())); student.setParentPhone(trim(request.parentPhone())); student.setParentEmail(trim(request.parentEmail()));
        student.setParentRelationship(trim(request.parentRelationship())); student.setEnrollmentDate(request.enrollmentDate()); student.setNote(trim(request.note()));
    }

    private void applyStudent(Student student, UpdateStudentRequest request) {
        if (request.email() != null) student.setEmail(trim(request.email())); if (request.username() != null) student.setUsername(trim(request.username()));
        if (request.gender() != null) student.setGender(trim(request.gender())); if (request.birthday() != null) student.setBirthday(request.birthday());
        if (request.phone() != null) student.setPhone(trim(request.phone())); if (request.address() != null) student.setAddress(trim(request.address()));
        if (request.parentName() != null) student.setParentName(trim(request.parentName())); if (request.parentPhone() != null) student.setParentPhone(trim(request.parentPhone()));
        if (request.parentEmail() != null) student.setParentEmail(trim(request.parentEmail())); if (request.parentRelationship() != null) student.setParentRelationship(trim(request.parentRelationship()));
        if (request.enrollmentDate() != null) student.setEnrollmentDate(request.enrollmentDate()); if (request.note() != null) student.setNote(trim(request.note()));
    }

    private void audit(UserAccessContext access, String action, String resourceId, Map<String, Object> metadata) {
        UserActivity activity = new UserActivity();
        activity.setId(IdGenerator.newId()); activity.setUserId(access.userId()); activity.setTenantId(access.tenantId());
        activity.setAction(action); activity.setDescription("LMS operational mutation"); activity.setMetadata(metadata);
        activity.setCreatedAt(OffsetDateTime.now()); activities.save(activity);
    }

    private String status(String value, String fallback) {
        String normalized = value == null || value.isBlank() ? fallback : value.trim().toUpperCase(Locale.ROOT);
        if (!ACTIVE_STATUSES.contains(normalized)) throw new BadRequestException("Unsupported status.");
        return normalized;
    }
    private String required(String value, String name) { if (value == null || value.isBlank()) throw new BadRequestException(name + " is required."); return value.trim(); }
    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private String normalize(String value) { return StudentIdentity.normalize(value); }
    private String normalizeKey(String value) { String key = trim(value); return key == null ? null : key.length() > 255 ? key.substring(0, 255) : key; }
}
