package com.erg.ergspringboot.lms;

import static com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.*;
import static com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.*;

import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.security.ErgPolicyService;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.lms.internal.core.ClassTeacherService;
import com.erg.ergspringboot.lms.internal.core.LmsOperationalCommandService;
import com.erg.ergspringboot.lms.internal.core.StudentCredentialResetService;
import com.erg.ergspringboot.lms.internal.core.StudentRollService;
import java.util.List;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/** Public LMS boundary for school-directory write commands. */
@Service
public class LmsOperationalOperations {
    private final LmsOperationalCommandService commands;
    private final StudentCredentialResetService credentials;
    private final ClassTeacherService classTeachers;
    private final ErgPolicyService policy;
    private final StudentRollService roll;

    public LmsOperationalOperations(LmsOperationalCommandService commands, StudentCredentialResetService credentials,
                                    ClassTeacherService classTeachers, ErgPolicyService policy, StudentRollService roll) {
        this.roll = roll;
        this.commands = commands;
        this.credentials = credentials;
        this.classTeachers = classTeachers;
        this.policy = policy;
    }

    /** The academic office (lms.student.manage) adds students straight in; a student a teacher adds waits for its approval. */
    public boolean canApproveStudents() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof ErgPrincipal principal
                && policy.isAllowedAny(principal, null, principal.tenantId(), List.of("lms.student.manage", "*"));
    }

    public StudentResponse decidePendingStudent(String schoolId, String studentId, boolean approve, UserAccessContext access) {
        if (!canApproveStudents()) throw new ForbiddenException("Only the academic office approves students.");
        return commands.decidePendingStudent(schoolId, studentId, approve, access);
    }

    public StudentCredentialResetResponse resetStudentCredential(UserAccessContext access, String classId, String studentId, String requestId, String ip, String userAgent) { return credentials.reset(access, classId, studentId, requestId, ip, userAgent); }
    /** Login id of the class's hidden "Học sinh thử", created (or, with reset, recreated) for a teacher's preview. */
    public String previewStudentLogin(UserAccessContext access, String classId, boolean reset) { return commands.previewStudentLogin(access, credentials.scopedClass(access, classId), reset); }
    public StudentLoginLockResponse studentLoginLock(UserAccessContext access, String classId, String studentId) { return credentials.lockStatus(access, classId, studentId); }
    public StudentDevicesResponse studentDevices(UserAccessContext access, String classId, String studentId) { return credentials.devices(access, classId, studentId); }
    public StudentDevicesResponse removeStudentDevice(UserAccessContext access, String classId, String studentId, String deviceId, String requestId, String ip, String userAgent) { return credentials.removeDevice(access, classId, studentId, deviceId, requestId, ip, userAgent); }
    public StudentDevicesResponse approveStudentDevice(UserAccessContext access, String classId, String studentId, String deviceId, String requestId, String ip, String userAgent) { return credentials.approveDevice(access, classId, studentId, deviceId, requestId, ip, userAgent); }
    public StudentLoginLockResponse disableStudentLogin(UserAccessContext access, String classId, String studentId, String requestId, String ip, String userAgent) { return credentials.disable(access, classId, studentId, requestId, ip, userAgent); }
    public StudentLoginLockResponse unlockStudentLogin(UserAccessContext access, String classId, String studentId, String requestId, String ip, String userAgent) { return credentials.unlock(access, classId, studentId, requestId, ip, userAgent); }

    public SchoolClassTeachers classTeachers(String schoolId, UserAccessContext access) { return classTeachers.read(schoolId, access); }
    public List<String> replaceTeacherClasses(String schoolId, String teacherUserId, List<String> classIds, UserAccessContext access) { return classTeachers.replace(schoolId, teacherUserId, classIds, access); }
    public ClassResponse createClass(String schoolId, CreateClassRequest request, UserAccessContext access) { return commands.createClass(schoolId, request, access); }
    public ClassResponse updateClass(String schoolId, String classId, UpdateClassRequest request, UserAccessContext access) { return commands.updateClass(schoolId, classId, request, access); }
    public ClassResponse archiveClass(String schoolId, String classId, Long version, UserAccessContext access) { return commands.archiveClass(schoolId, classId, version, access); }
    public StudentResponse createStudent(String schoolId, CreateStudentRequest request, UserAccessContext access) { return commands.createStudent(schoolId, request, access, !canApproveStudents()); }
    public StudentResponse updateStudent(String schoolId, String studentId, UpdateStudentRequest request, UserAccessContext access) { return commands.updateStudent(schoolId, studentId, request, access); }
    /** Teacher of the class, or the office: report that a student left, or take the report back. */
    public StudentResponse requestStudentWithdrawal(UserAccessContext access, String classId, String studentId, String reason) { return roll.requestWithdrawal(credentials.scopedClass(access, classId), studentId, reason, access); }
    public StudentResponse cancelStudentWithdrawal(UserAccessContext access, String classId, String studentId) { return roll.cancelWithdrawal(credentials.scopedClass(access, classId), studentId, access); }
    public StudentResponse deactivateStudent(String schoolId, String studentId, UserAccessContext access) {
        if (!canApproveStudents()) throw new ForbiddenException("Only the academic office takes a student off the roll.");
        return roll.deactivate(schoolId, studentId, access);
    }
    public StudentResponse restoreStudent(String schoolId, String studentId, UserAccessContext access) {
        if (!canApproveStudents()) throw new ForbiddenException("Only the academic office puts a student back on the roll.");
        return roll.restore(schoolId, studentId, access);
    }
    public ClassResponse mergeClasses(String schoolId, String targetClassId, List<String> sourceClassIds, UserAccessContext access) { return roll.mergeClasses(schoolId, targetClassId, sourceClassIds, access); }
    public StudentResponse archiveStudent(String schoolId, String studentId, Long version, UserAccessContext access) {
        commands.archiveStudent(schoolId, studentId, version, access); // checks the record version
        return roll.deactivate(schoolId, studentId, access); // same end state, and the student login is turned off
    }
    public BulkStudentImportResponse importStudents(String schoolId, BulkStudentImportRequest request, String key, UserAccessContext access) { return commands.importStudents(schoolId, request, key, access, !canApproveStudents()); }
    public EnrollmentResponse enroll(EnrollStudentRequest request, String key, UserAccessContext access) { return commands.enroll(request, key, access); }
    public BulkEnrollmentResponse bulkEnroll(BulkEnrollRequest request, String key, UserAccessContext access) { return commands.bulkEnroll(request, key, access); }
}
