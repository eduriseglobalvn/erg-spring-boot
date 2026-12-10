package com.erg.ergspringboot.lms;

import static com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.*;
import static com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.*;

import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.lms.internal.core.ClassTeacherService;
import com.erg.ergspringboot.lms.internal.core.LmsOperationalCommandService;
import com.erg.ergspringboot.lms.internal.core.StudentCredentialResetService;
import java.util.List;
import org.springframework.stereotype.Service;

/** Public LMS boundary for school-directory write commands. */
@Service
public class LmsOperationalOperations {
    private final LmsOperationalCommandService commands;
    private final StudentCredentialResetService credentials;
    private final ClassTeacherService classTeachers;

    public LmsOperationalOperations(LmsOperationalCommandService commands, StudentCredentialResetService credentials,
                                    ClassTeacherService classTeachers) {
        this.commands = commands;
        this.credentials = credentials;
        this.classTeachers = classTeachers;
    }

    public StudentCredentialResetResponse resetStudentCredential(UserAccessContext access, String classId, String studentId, String requestId, String ip, String userAgent) { return credentials.reset(access, classId, studentId, requestId, ip, userAgent); }
    public StudentLoginLockResponse studentLoginLock(UserAccessContext access, String classId, String studentId) { return credentials.lockStatus(access, classId, studentId); }
    public StudentDevicesResponse studentDevices(UserAccessContext access, String classId, String studentId) { return credentials.devices(access, classId, studentId); }
    public StudentDevicesResponse removeStudentDevice(UserAccessContext access, String classId, String studentId, String deviceId, String requestId, String ip, String userAgent) { return credentials.removeDevice(access, classId, studentId, deviceId, requestId, ip, userAgent); }
    public StudentDevicesResponse approveStudentDevice(UserAccessContext access, String classId, String studentId, String deviceId, String requestId, String ip, String userAgent) { return credentials.approveDevice(access, classId, studentId, deviceId, requestId, ip, userAgent); }
    public StudentLoginLockResponse unlockStudentLogin(UserAccessContext access, String classId, String studentId, String requestId, String ip, String userAgent) { return credentials.unlock(access, classId, studentId, requestId, ip, userAgent); }

    public SchoolClassTeachers classTeachers(String schoolId, UserAccessContext access) { return classTeachers.read(schoolId, access); }
    public List<String> replaceTeacherClasses(String schoolId, String teacherUserId, List<String> classIds, UserAccessContext access) { return classTeachers.replace(schoolId, teacherUserId, classIds, access); }
    public ClassResponse createClass(String schoolId, CreateClassRequest request, UserAccessContext access) { return commands.createClass(schoolId, request, access); }
    public ClassResponse updateClass(String schoolId, String classId, UpdateClassRequest request, UserAccessContext access) { return commands.updateClass(schoolId, classId, request, access); }
    public ClassResponse archiveClass(String schoolId, String classId, Long version, UserAccessContext access) { return commands.archiveClass(schoolId, classId, version, access); }
    public StudentResponse createStudent(String schoolId, CreateStudentRequest request, UserAccessContext access) { return commands.createStudent(schoolId, request, access); }
    public StudentResponse updateStudent(String schoolId, String studentId, UpdateStudentRequest request, UserAccessContext access) { return commands.updateStudent(schoolId, studentId, request, access); }
    public StudentResponse archiveStudent(String schoolId, String studentId, Long version, UserAccessContext access) { return commands.archiveStudent(schoolId, studentId, version, access); }
    public BulkStudentImportResponse importStudents(String schoolId, BulkStudentImportRequest request, String key, UserAccessContext access) { return commands.importStudents(schoolId, request, key, access); }
    public EnrollmentResponse enroll(EnrollStudentRequest request, String key, UserAccessContext access) { return commands.enroll(request, key, access); }
    public BulkEnrollmentResponse bulkEnroll(BulkEnrollRequest request, String key, UserAccessContext access) { return commands.bulkEnroll(request, key, access); }
}
