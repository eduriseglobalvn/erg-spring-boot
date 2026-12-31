package com.erg.ergspringboot.lms.internal.core;

import static com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.ClassResponse;
import static com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.StudentResponse;
import static com.erg.ergspringboot.lms.internal.core.LmsOperationalCommandService.PENDING_APPROVAL;
import static com.erg.ergspringboot.lms.internal.core.LmsOperationalResponseMapper.classResponse;
import static com.erg.ergspringboot.lms.internal.core.LmsOperationalResponseMapper.studentResponse;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentEnrollment;
import com.erg.ergspringboot.lms.persistence.StudentEnrollmentRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.persistence.UserActivity;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who is on a class roll (erg-system#586): a teacher reports that a student left, the academic office takes the
 * student off the roll or puts them back, and classes merge into one. Nothing is deleted here: a student who left
 * keeps scores, attendance and XP, and a merged class is archived so its class log and teaching hours stay readable.
 * Every command sets a state, so repeating it is safe.
 */
@Service
public class StudentRollService {

    private static final Set<String> ON_ROLL = Set.of("ACTIVE", "ENROLLED", "AT_RISK");

    private final ClassroomRepository classrooms;
    private final StudentRepository students;
    private final StudentEnrollmentRepository enrollments;
    private final UserActivityRepository activities;
    private final UserRepository users;
    private final LmsOperationalScopeGuard guard;
    private final LmsReadCacheInvalidator caches;
    private final ClassAssignmentBackfill assignmentBackfill;

    StudentRollService(ClassroomRepository classrooms, StudentRepository students, StudentEnrollmentRepository enrollments,
                       EducationUnitRepository schools, UserActivityRepository activities, UserRepository users,
                       LmsReadCacheInvalidator caches, ClassAssignmentBackfill assignmentBackfill) {
        this.classrooms = classrooms;
        this.students = students;
        this.enrollments = enrollments;
        this.activities = activities;
        this.users = users;
        this.guard = new LmsOperationalScopeGuard(classrooms, students, schools);
        this.caches = caches;
        this.assignmentBackfill = assignmentBackfill;
    }

    /**
     * A teacher reports that a student of their class left. The student stays on the roll, with the request on the
     * row, until the academic office deactivates them or the request is taken back. Reporting again updates the reason.
     */
    @Transactional
    public StudentResponse requestWithdrawal(Classroom classroom, String studentId, String reason, UserAccessContext access) {
        Student student = classStudent(classroom, studentId, access);
        if (!onRoll(student)) throw new ConflictException("Only a student on the roll can be reported as having left.");
        String text = reason == null || reason.isBlank() ? null : reason.trim();
        student.setWithdrawalRequestedAt(OffsetDateTime.now());
        student.setWithdrawalRequestedBy(access.userId());
        student.setWithdrawalReason(text == null ? null : text.length() > 500 ? text.substring(0, 500) : text);
        return saved(student, access, "LMS_STUDENT_WITHDRAWAL_REQUESTED");
    }

    /** Takes a withdrawal request back (the teacher) or turns it down (the office); the student stays on the roll. */
    @Transactional
    public StudentResponse cancelWithdrawal(Classroom classroom, String studentId, UserAccessContext access) {
        Student student = classStudent(classroom, studentId, access);
        clearWithdrawal(student);
        return saved(student, access, "LMS_STUDENT_WITHDRAWAL_CANCELLED");
    }

    /**
     * Academic office: confirms a withdrawal request, or takes a student off the roll without one. The student login
     * is turned off; the reason of the request stays on the row.
     */
    @Transactional
    public StudentResponse deactivate(String schoolId, String studentId, UserAccessContext access) {
        Student student = schoolStudent(schoolId, studentId, access);
        student.setStatus("ARCHIVED");
        setStudentLoginStatus(student.getAuthUserId(), "INACTIVE");
        return saved(student, access, "LMS_STUDENT_ARCHIVED");
    }

    /** Academic office: a student who left is back on the roll of their class and can sign in again. */
    @Transactional
    public StudentResponse restore(String schoolId, String studentId, UserAccessContext access) {
        Student student = schoolStudent(schoolId, studentId, access);
        student.setStatus("ACTIVE");
        clearWithdrawal(student);
        setStudentLoginStatus(student.getAuthUserId(), "ACTIVE");
        if (assignmentBackfill != null) assignmentBackfill.grantOpenClassAssignments(student); // work given while they were away
        return saved(student, access, "LMS_STUDENT_RESTORED");
    }

    /**
     * Moves every student of the source classes into the target class and archives the sources. A source is never
     * deleted. Students who had left move too but stay off the roll. Repeating the call finds the sources empty and
     * archived, and changes nothing.
     */
    @Transactional
    public ClassResponse mergeClasses(String schoolId, String targetClassId, List<String> sourceClassIds, UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        Classroom target = guard.scopedClass(access, targetClassId, schoolId);
        if ("ARCHIVED".equalsIgnoreCase(target.getStatus())) throw new ConflictException("The target class is archived.");
        List<String> sourceIds = sourceClassIds == null ? List.of() : sourceClassIds.stream()
                .filter(id -> id != null && !id.isBlank() && !id.equals(targetClassId)).distinct().toList();
        if (sourceIds.isEmpty()) throw new BadRequestException("Choose at least one class to merge into the target class.");
        Set<String> logins = new LinkedHashSet<>();
        for (String sourceId : sourceIds) {
            Classroom source = guard.scopedClass(access, sourceId, schoolId);
            for (Student student : students.findByTenantIdAndAcademicClassIdOrderByFullNameAsc(access.tenantId(), sourceId)) {
                if (student.isPreview()) continue; // the hidden "Học sinh thử" belongs to its own class
                student.setAcademicClassId(target.getId());
                students.save(student);
                if (!onRoll(student)) continue;
                recordEnrollment(student, target, access);
                if (assignmentBackfill != null) assignmentBackfill.grantOpenClassAssignments(student);
                if (student.getAuthUserId() != null) logins.add(student.getAuthUserId());
            }
            source.setStatus("ARCHIVED");
            classrooms.save(source);
            audit(access, "LMS_CLASS_MERGED", source.getId(), Map.of("schoolId", schoolId, "targetClassId", target.getId()));
        }
        caches.evictClassWorkspaces(access.tenantId(), Stream.concat(sourceIds.stream(), Stream.of(target.getId())).toArray(String[]::new));
        caches.evictStudentIdentity(access.tenantId(), logins.toArray(String[]::new));
        evictSchool(access.tenantId(), schoolId);
        return classResponse(target);
    }

    /** The enrolment row of a student placed in a class by a merge; a row for the same class and year is reused. */
    private void recordEnrollment(Student student, Classroom classroom, UserAccessContext access) {
        String year = classroom.getAcademicYear() == null || classroom.getAcademicYear().isBlank() ? null : classroom.getAcademicYear().trim();
        StudentEnrollment enrollment = enrollments.findByTenantIdAndStudentIdAndClassIdAndAcademicYear(
                access.tenantId(), student.getId(), classroom.getId(), year).orElseGet(StudentEnrollment::new);
        enrollment.setId(enrollment.getId() == null ? IdGenerator.newId() : enrollment.getId());
        enrollment.setTenantId(access.tenantId());
        enrollment.setSchoolId(student.getSchoolId());
        enrollment.setStudentId(student.getId());
        enrollment.setClassId(classroom.getId());
        enrollment.setAcademicYear(year);
        enrollment.setStatus("ENROLLED");
        enrollment.setCreatedBy(access.userId());
        enrollments.save(enrollment);
    }

    private Student classStudent(Classroom classroom, String studentId, UserAccessContext access) {
        Student student = guard.student(access, studentId);
        if (!classroom.getId().equals(student.getAcademicClassId())) throw new ResourceNotFoundException("Student not found in this class.");
        return student;
    }

    /** A student waiting for approval leaves that queue through approve/reject only. */
    private Student schoolStudent(String schoolId, String studentId, UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        Student student = guard.student(access, studentId);
        if (!schoolId.equals(student.getSchoolId())) throw new ResourceNotFoundException("Student not found.");
        if (PENDING_APPROVAL.equals(student.getStatus())) throw new ConflictException("Student is waiting for approval.");
        return student;
    }

    /** On the roll: the statuses the rosters list (see StudentRepository); a row without a status counts as on the roll. */
    private boolean onRoll(Student student) {
        return student.getStatus() == null || ON_ROLL.contains(student.getStatus().toUpperCase(Locale.ROOT));
    }

    private void clearWithdrawal(Student student) {
        student.setWithdrawalRequestedAt(null);
        student.setWithdrawalRequestedBy(null);
        student.setWithdrawalReason(null);
    }

    /** Only a student login is switched: a staff account linked to a student row keeps working. */
    private void setStudentLoginStatus(String userId, String status) {
        if (userId == null) return;
        users.findById(userId).filter(user -> "STUDENT".equalsIgnoreCase(user.getAccountType()))
                .ifPresent(user -> { user.setStatus(status); users.save(user); });
    }

    private StudentResponse saved(Student student, UserAccessContext access, String action) {
        Student saved = students.save(student);
        audit(access, action, saved.getId(), Map.of("schoolId", saved.getSchoolId()));
        caches.evictClassWorkspaces(access.tenantId(), saved.getAcademicClassId());
        caches.evictStudentIdentity(access.tenantId(), saved.getAuthUserId());
        evictSchool(access.tenantId(), saved.getSchoolId());
        return studentResponse(saved);
    }

    private void evictSchool(String tenantId, String schoolId) {
        caches.evictScopesAfterCommit(tenantId, Map.of(
                "lmsClassesBySchool", List.of(schoolId), "lcmsSchoolOperationsV2", List.of(schoolId)));
        caches.evictAfterCommit(tenantId, List.of("lcmsSchoolDirectoryV2"));
    }

    private void audit(UserAccessContext access, String action, String resourceId, Map<String, Object> metadata) {
        UserActivity activity = new UserActivity();
        activity.setId(IdGenerator.newId());
        activity.setUserId(access.userId());
        activity.setTenantId(access.tenantId());
        activity.setAction(action);
        activity.setDescription("LMS operational mutation");
        activity.setMetadata(metadata);
        activity.setCreatedAt(OffsetDateTime.now());
        activities.save(activity);
    }
}
