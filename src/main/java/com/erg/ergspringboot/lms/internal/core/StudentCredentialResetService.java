package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.StudentCredentialResetResponse;
import com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.StudentLoginLockResponse;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.ErgAuthProperties;
import com.erg.ergspringboot.platform.security.StudentAccountPolicy;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.CredentialHasher;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserActivity;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthLoginAttemptRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.utils.IdGenerator;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reissues a student's password for the staff who manage the student's class (BUG-A-008 / BUG-C-011). The default
 * password is returned and never logged or audited; a student is never forced to change it (STU-01).
 */
@Service
public class StudentCredentialResetService {

    private final ClassroomRepository classrooms;
    private final StudentRepository students;
    private final UserRepository users;
    private final UserRoleAssignmentRepository assignments;
    private final AuthSessionRepository sessions;
    private final UserActivityRepository activities;
    private final CredentialHasher passwords;
    private final com.erg.ergspringboot.users.persistence.auth.AuthLoginAttemptRepository loginAttempts;
    private final com.erg.ergspringboot.lms.LmsCallerPermissions permissions;
    private final ErgAuthProperties authProperties;

    public StudentCredentialResetService(ClassroomRepository classrooms, StudentRepository students, UserRepository users,
            UserRoleAssignmentRepository assignments, AuthSessionRepository sessions,
            UserActivityRepository activities, CredentialHasher passwords,
            com.erg.ergspringboot.users.persistence.auth.AuthLoginAttemptRepository loginAttempts,
            com.erg.ergspringboot.lms.LmsCallerPermissions permissions, ErgAuthProperties authProperties) {
        this.authProperties = authProperties;
        this.loginAttempts = loginAttempts;
        this.permissions = permissions;
        this.classrooms = classrooms;
        this.students = students;
        this.users = users;
        this.assignments = assignments;
        this.sessions = sessions;
        this.activities = activities;
        this.passwords = passwords;
    }

    @Transactional
    public StudentCredentialResetResponse reset(UserAccessContext access, String classId, String studentId,
            String requestId, String ipAddress, String userAgent) {
        StudentLogin target = studentLogin(access, classId, studentId);
        Student student = target.student();
        User user = target.user();
        String tenantId = access.tenantId();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        // Owner rule 21/11/2026: a reset always returns the student to the default password (erg.auth.student-default-password).
        String password = authProperties.getStudentDefaultPassword();
        user.setPasswordHash(passwords.hash(password));
        user.setMustChangePassword(false);
        users.save(user);
        List<AuthSession> active = sessions.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), tenantId);
        active.forEach(session -> { session.setRevokedAt(now); session.setRevokedReason("credential_reset"); });
        if (!active.isEmpty()) sessions.saveAll(active);
        loginAttempts.recordCredentialReset(user.getTenantId(), user.getId(), now);
        audit(access, user, "STUDENT_CREDENTIAL_RESET", "Student password reissued", requestId, ipAddress, userAgent,
                Map.of("classId", classId, "studentId", studentId, "revokedSessions", active.size()), now);
        return new StudentCredentialResetResponse(student.getId(), user.getUsername(), password);
    }

    /** Whether the student is in the temporary lockout after repeated wrong passwords, and until when. */
    @Transactional(readOnly = true)
    public StudentLoginLockResponse lockStatus(UserAccessContext access, String classId, String studentId) {
        StudentLogin target = studentLogin(access, classId, studentId);
        Optional<OffsetDateTime> until = lockedUntil(target.user(), OffsetDateTime.now(ZoneOffset.UTC));
        return new StudentLoginLockResponse(studentId, until.isPresent(), until.orElse(null));
    }

    /**
     * Lifts the temporary lockout without touching the password or sessions: the reset marker ends the lockout
     * scan, so the student can sign in again with the password they already have.
     */
    @Transactional
    public StudentLoginLockResponse unlock(UserAccessContext access, String classId, String studentId,
            String requestId, String ipAddress, String userAgent) {
        User user = studentLogin(access, classId, studentId).user();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Optional<OffsetDateTime> wasLockedUntil = lockedUntil(user, now);
        loginAttempts.recordCredentialReset(user.getTenantId(), user.getId(), now);
        Map<String, Object> metadata = new java.util.LinkedHashMap<>();
        metadata.put("classId", classId);
        metadata.put("studentId", studentId);
        metadata.put("wasLocked", wasLockedUntil.isPresent());
        wasLockedUntil.ifPresent(until -> metadata.put("lockedUntil", until.toString()));
        audit(access, user, "STUDENT_LOGIN_UNLOCKED", "Student login lockout lifted", requestId, ipAddress, userAgent,
                metadata, now);
        return new StudentLoginLockResponse(studentId, false, null);
    }

    private Optional<OffsetDateTime> lockedUntil(User user, OffsetDateTime now) {
        return AuthLoginAttemptRepository.lockedUntil(
                loginAttempts.findSignalsByUserId(user.getId(), PageRequest.of(0, AuthLoginAttemptRepository.LOCKOUT_SCAN_LIMIT)),
                Math.max(1, authProperties.getMaxFailedLogin()), authProperties.getFailedLoginWindow(),
                authProperties.getBlockDuration(), now);
    }

    private void audit(UserAccessContext access, User user, String action, String description, String requestId,
            String ipAddress, String userAgent, Map<String, Object> metadata, OffsetDateTime now) {
        UserActivity activity = new UserActivity();
        activity.setId(IdGenerator.newId());
        activity.setUserId(access.userId());
        activity.setTenantId(access.tenantId());
        activity.setAction(action);
        activity.setTargetUserId(user.getId());
        activity.setDescription(description);
        activity.setIpAddress(ipAddress);
        activity.setUserAgent(userAgent);
        activity.setRequestId(requestId);
        activity.setMetadata(metadata);
        activity.setCreatedAt(now);
        activities.save(activity);
    }

    private record StudentLogin(Student student, User user) {}

    /** Class scope, class membership and the student-only check shared by reset, lock status and unlock. */
    private StudentLogin studentLogin(UserAccessContext access, String classId, String studentId) {
        String tenantId = access.tenantId();
        Classroom classroom = classrooms.findByTenantIdAndId(tenantId, classId)
                .orElseThrow(() -> new ResourceNotFoundException("Class not found."));
        // Teachers: only a class they manage. Student managers (PĐT, admin) have no class scope, so their
        // school scope decides (BUG-A-008).
        boolean inScope = access.managedClassIds().contains(classId)
                || (access.canAccessEducationUnit(classroom.getSchoolId())
                        && (access.canAccessClass(classId) || permissions.hasAny("lms.student.manage", "*")));
        if (!inScope) throw new ForbiddenException("You can only manage students of your own classes.");
        Student student = students.findByTenantIdAndId(tenantId, studentId)
                .filter(s -> classId.equals(s.getAcademicClassId()))
                .orElseThrow(() -> new ResourceNotFoundException("Student not found in this class."));
        if (student.getAuthUserId() == null) throw new ResourceNotFoundException("Student has no login account.");
        User user = users.findByIdAndTenantId(student.getAuthUserId(), tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Student has no login account."));
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        // Never let this route rotate a staff login that happens to be linked to a student record.
        if (!StudentAccountPolicy.isStudentOnly(user, assignments.findActiveForUser(user.getId(), tenantId, now), now)) {
            throw new ForbiddenException("Only student accounts can be reset here.");
        }
        return new StudentLogin(student, user);
    }
}
