package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.StudentCredentialResetResponse;
import com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.StudentDeviceResponse;
import com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.StudentDevicesResponse;
import com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.StudentLoginLockResponse;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.ErgAuthProperties;
import com.erg.ergspringboot.platform.security.EffectiveGrants;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.CredentialHasher;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserActivity;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthDeviceApproval;
import com.erg.ergspringboot.users.persistence.auth.AuthDeviceApprovalRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthLoginAttemptRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.utils.IdGenerator;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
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
    private EffectiveGrants grants;
    private final AuthSessionRepository sessions;
    private final UserActivityRepository activities;
    private final CredentialHasher passwords;
    private final com.erg.ergspringboot.users.persistence.auth.AuthLoginAttemptRepository loginAttempts;
    private final com.erg.ergspringboot.lms.LmsCallerPermissions permissions;
    private final ErgAuthProperties authProperties;
    private AuthDeviceApprovalRepository deviceApprovals;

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
        this.grants = new EffectiveGrants(assignments);
        this.sessions = sessions;
        this.activities = activities;
        this.passwords = passwords;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEffectiveGrants(EffectiveGrants grants) {
        this.grants = grants;
    }

    @org.springframework.beans.factory.annotation.Autowired
    void setDeviceApprovalRepository(AuthDeviceApprovalRepository deviceApprovals) {
        this.deviceApprovals = deviceApprovals;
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
        return new StudentLoginLockResponse(studentId, until.isPresent(), until.orElse(null), disabled(target));
    }

    /**
     * The teacher's "Khoá tài khoản" (BUG-112): the login is turned off until unlocked, and every open session ends.
     * Uses status INACTIVE, which sign-in already refuses.
     */
    @Transactional
    public StudentLoginLockResponse disable(UserAccessContext access, String classId, String studentId,
            String requestId, String ipAddress, String userAgent) {
        StudentLogin target = studentLogin(access, classId, studentId);
        if (LmsOperationalCommandService.PENDING_APPROVAL.equals(target.student().getStatus())) {
            throw new BadRequestException("This student is still waiting for approval.");
        }
        User user = target.user();
        String tenantId = access.tenantId();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        user.setStatus("INACTIVE");
        users.save(user);
        List<AuthSession> active = sessions.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), tenantId);
        active.forEach(session -> { session.setRevokedAt(now); session.setRevokedReason("status_changed_inactive"); });
        if (!active.isEmpty()) sessions.saveAll(active);
        audit(access, user, "STUDENT_LOGIN_DISABLED", "Student login turned off by the teacher", requestId, ipAddress,
                userAgent, Map.of("classId", classId, "studentId", studentId, "revokedSessions", active.size()), now);
        return new StudentLoginLockResponse(studentId, false, null, true);
    }

    /** Turned off by a teacher; an INACTIVE login waiting for approval is not the teacher's lock. */
    private static boolean disabled(StudentLogin target) {
        return "INACTIVE".equalsIgnoreCase(target.user().getStatus())
                && !LmsOperationalCommandService.PENDING_APPROVAL.equals(target.student().getStatus());
    }

    /**
     * Lifts the temporary lockout, and the teacher's "Khoá tài khoản", without touching the password or sessions: the reset marker ends the lockout
     * scan, so the student can sign in again with the password they already have.
     */
    @Transactional
    public StudentLoginLockResponse unlock(UserAccessContext access, String classId, String studentId,
            String requestId, String ipAddress, String userAgent) {
        StudentLogin target = studentLogin(access, classId, studentId);
        if (StudentLoginSuspension.INACTIVE.equalsIgnoreCase(target.student().getStatus())) {
            throw new BadRequestException("This student is suspended."); // only the admin's status change reopens the login
        }
        User user = target.user();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Optional<OffsetDateTime> wasLockedUntil = lockedUntil(user, now);
        loginAttempts.recordCredentialReset(user.getTenantId(), user.getId(), now);
        boolean wasDisabled = disabled(target);
        if (wasDisabled) { user.setStatus("ACTIVE"); users.save(user); }
        Map<String, Object> metadata = new java.util.LinkedHashMap<>();
        metadata.put("classId", classId);
        metadata.put("studentId", studentId);
        metadata.put("wasLocked", wasLockedUntil.isPresent());
        metadata.put("wasDisabled", wasDisabled);
        wasLockedUntil.ifPresent(until -> metadata.put("lockedUntil", until.toString()));
        audit(access, user, "STUDENT_LOGIN_UNLOCKED", "Student login lockout lifted", requestId, ipAddress, userAgent,
                metadata, now);
        return new StudentLoginLockResponse(studentId, false, null, false);
    }

    /** The student's signed-in devices and the ones waiting for approval past the device limit (BUG-056). */
    @Transactional(readOnly = true)
    public StudentDevicesResponse devices(UserAccessContext access, String classId, String studentId) {
        return devicesOf(access.tenantId(), studentId, studentLogin(access, classId, studentId).user());
    }

    /** Signs the device out and forgets any approval for it, which frees its slot at once. */
    @Transactional
    public StudentDevicesResponse removeDevice(UserAccessContext access, String classId, String studentId,
            String deviceId, String requestId, String ipAddress, String userAgent) {
        User user = studentLogin(access, classId, studentId).user();
        String tenantId = access.tenantId();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<AuthSession> device = liveSessions(user, tenantId, now).stream()
                .filter(session -> deviceId.equals(deviceOf(session))).toList();
        device.forEach(session -> { session.setRevokedAt(now); session.setRevokedReason("teacher_removed"); });
        if (!device.isEmpty()) sessions.saveAll(device);
        deviceApprovals.findByTenantIdAndUserIdAndDeviceId(tenantId, user.getId(), deviceId).ifPresent(deviceApprovals::delete);
        audit(access, user, "STUDENT_DEVICE_REMOVED", "Student device signed out", requestId, ipAddress, userAgent,
                Map.of("classId", classId, "studentId", studentId, "deviceId", deviceId, "revokedSessions", device.size()), now);
        return devicesOf(tenantId, studentId, user);
    }

    /** Lets one more device in past the limit; the approval is used up by that device's next login. */
    @Transactional
    public StudentDevicesResponse approveDevice(UserAccessContext access, String classId, String studentId,
            String deviceId, String requestId, String ipAddress, String userAgent) {
        User user = studentLogin(access, classId, studentId).user();
        String tenantId = access.tenantId();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        AuthDeviceApproval approval = deviceApprovals.findByTenantIdAndUserIdAndDeviceId(tenantId, user.getId(), deviceId)
                .orElseThrow(() -> new ResourceNotFoundException("No device is waiting for approval."));
        approval.setStatus(AuthDeviceApproval.APPROVED);
        approval.setDecidedBy(access.userId());
        deviceApprovals.save(approval);
        audit(access, user, "STUDENT_DEVICE_APPROVED", "Student device approved past the device limit", requestId,
                ipAddress, userAgent, Map.of("classId", classId, "studentId", studentId, "deviceId", deviceId), now);
        return devicesOf(tenantId, studentId, user);
    }

    private StudentDevicesResponse devicesOf(String tenantId, String studentId, User user) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime idleBefore = now.minus(authProperties.getDeviceIdleTimeout());
        Map<String, StudentDeviceResponse> devices = new LinkedHashMap<>();
        for (AuthSession session : liveSessions(user, tenantId, now)) {
            OffsetDateTime seen = session.getLastActiveAt() != null ? session.getLastActiveAt() : session.getCreatedAt();
            devices.merge(deviceOf(session), new StudentDeviceResponse(deviceOf(session), session.getDeviceName(),
                    seen != null && seen.isBefore(idleBefore) ? "IDLE" : "ACTIVE", seen),
                    (left, right) -> newer(left, right) == left ? left : right);
        }
        List<StudentDeviceResponse> list = new ArrayList<>(devices.values());
        list.sort(Comparator.comparing(StudentDeviceResponse::lastActiveAt, Comparator.nullsLast(Comparator.reverseOrder())));
        for (AuthDeviceApproval approval : deviceApprovals.findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, user.getId())) {
            if (!devices.containsKey(approval.getDeviceId())) {
                list.add(new StudentDeviceResponse(approval.getDeviceId(), approval.getDeviceName(), approval.getStatus(),
                        approval.getUpdatedAt()));
            }
        }
        return new StudentDevicesResponse(studentId, authProperties.getStudentDeviceLimit(), list);
    }

    private static StudentDeviceResponse newer(StudentDeviceResponse left, StudentDeviceResponse right) {
        if (left.lastActiveAt() == null) return right;
        if (right.lastActiveAt() == null) return left;
        return right.lastActiveAt().isAfter(left.lastActiveAt()) ? right : left;
    }

    private List<AuthSession> liveSessions(User user, String tenantId, OffsetDateTime now) {
        return sessions.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), tenantId).stream()
                .filter(session -> session.getExpiresAt() != null && session.getExpiresAt().isAfter(now))
                .toList();
    }

    private static String deviceOf(AuthSession session) {
        return session.getDeviceId() == null || session.getDeviceId().isBlank() ? "web" : session.getDeviceId().trim();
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

    /** The class, if the caller may manage its students: teachers only their own classes, PĐT/admin by school scope. */
    public Classroom scopedClass(UserAccessContext access, String classId) {
        Classroom classroom = classrooms.findByTenantIdAndId(access.tenantId(), classId)
                .orElseThrow(() -> new ResourceNotFoundException("Class not found."));
        // Teachers: only a class they manage. Student managers (PĐT, admin) have no class scope, so their
        // school scope decides (BUG-A-008).
        boolean inScope = access.managedClassIds().contains(classId)
                || (access.canAccessEducationUnit(classroom.getSchoolId())
                        && (access.canAccessClass(classId) || permissions.hasAny("lms.student.manage", "*")));
        if (!inScope) throw new ForbiddenException("You can only manage students of your own classes.");
        return classroom;
    }

    /** Class scope, class membership and the student-only check shared by reset, lock status and unlock. */
    private StudentLogin studentLogin(UserAccessContext access, String classId, String studentId) {
        String tenantId = access.tenantId();
        scopedClass(access, classId);
        Student student = students.findByTenantIdAndId(tenantId, studentId)
                .filter(s -> classId.equals(s.getAcademicClassId()))
                .orElseThrow(() -> new ResourceNotFoundException("Student not found in this class."));
        if (student.getAuthUserId() == null) throw new ResourceNotFoundException("Student has no login account.");
        User user = users.findByIdAndTenantId(student.getAuthUserId(), tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Student has no login account."));
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        // Never let this route rotate a staff login that happens to be linked to a student record.
        if (!grants.isStudentOnly(user, now)) {
            throw new ForbiddenException("Only student accounts can be reset here.");
        }
        return new StudentLogin(student, user);
    }
}
