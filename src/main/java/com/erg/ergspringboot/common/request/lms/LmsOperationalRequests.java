package com.erg.ergspringboot.common.request.lms;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/** Typed command payloads for the Admin LMS operational directory. */
public final class LmsOperationalRequests {
    private LmsOperationalRequests() {}

    public record CreateClassRequest(
            @NotBlank @Size(max = 255) String name,
            @Size(max = 64) String grade,
            @Size(max = 64) String academicYear,
            @Size(max = 36) String homeroomTeacherId,
            @Size(max = 32) String status
    ) {}

    public record UpdateClassRequest(
            Long version,
            @Size(max = 255) String name,
            @Size(max = 64) String grade,
            @Size(max = 64) String academicYear,
            @Size(max = 36) String homeroomTeacherId,
            @Size(max = 32) String status
    ) {}

    public record CreateStudentRequest(
            /** Optional: a blank code gets a generated one (HS-XXXXXX). */
            @Size(max = 255) String studentCode,
            @NotBlank @Size(max = 255) String fullName,
            String academicClassId,
            @Email @Size(max = 255) String email,
            @Size(max = 255) String username,
            @Size(max = 32) String gender,
            OffsetDateTime birthday,
            @Size(max = 64) String phone,
            @Size(max = 1000) String address,
            @Size(max = 255) String parentName,
            @Size(max = 64) String parentPhone,
            @Email @Size(max = 255) String parentEmail,
            @Size(max = 64) String parentRelationship,
            OffsetDateTime enrollmentDate,
            @Size(max = 1000) String note,
            @Size(max = 32) String status,
            /** Links the LMS student to its login account; validated against the caller's tenant. */
            @Size(max = 36) String authUserId,
            /** When set (and no authUserId), the import also creates the student's login account with this password. */
            @Size(min = 6, max = 128) String password
    ) {
        public CreateStudentRequest(String studentCode, String fullName, String academicClassId, String email,
                String username, String gender, OffsetDateTime birthday, String phone, String address,
                String parentName, String parentPhone, String parentEmail, String parentRelationship,
                OffsetDateTime enrollmentDate, String note, String status) {
            this(studentCode, fullName, academicClassId, email, username, gender, birthday, phone, address,
                    parentName, parentPhone, parentEmail, parentRelationship, enrollmentDate, note, status, null, null);
        }
    }

    /**
     * One transaction: if any row fails, none of the classes, students or logins of the request stay.
     * {@code classes} are created first; a row whose {@code academicClassId} is the name of one of them joins that class.
     */
    public record BulkStudentImportRequest(
            @NotEmpty @Size(max = 2000) List<@Valid CreateStudentRequest> items,
            @Size(max = 200) List<@Valid CreateClassRequest> classes
    ) {
        public BulkStudentImportRequest(List<CreateStudentRequest> items) {
            this(items, null);
        }
    }

    public record UpdateStudentRequest(
            Long version,
            @Size(max = 255) String studentCode,
            @Size(max = 255) String fullName,
            String academicClassId,
            @Email @Size(max = 255) String email,
            @Size(max = 255) String username,
            @Size(max = 32) String gender,
            OffsetDateTime birthday,
            @Size(max = 64) String phone,
            @Size(max = 1000) String address,
            @Size(max = 255) String parentName,
            @Size(max = 64) String parentPhone,
            @Email @Size(max = 255) String parentEmail,
            @Size(max = 64) String parentRelationship,
            OffsetDateTime enrollmentDate,
            @Size(max = 1000) String note,
            @Size(max = 32) String status,
            /** Links (or re-links) the LMS student to its login account; blank keeps the current link. */
            @Size(max = 36) String authUserId
    ) {
        public UpdateStudentRequest(Long version, String studentCode, String fullName, String academicClassId,
                String email, String username, String gender, OffsetDateTime birthday, String phone, String address,
                String parentName, String parentPhone, String parentEmail, String parentRelationship,
                OffsetDateTime enrollmentDate, String note, String status) {
            this(version, studentCode, fullName, academicClassId, email, username, gender, birthday, phone, address,
                    parentName, parentPhone, parentEmail, parentRelationship, enrollmentDate, note, status, null);
        }
    }

    public record EnrollmentItem(
            @NotBlank String studentId,
            @NotBlank String classId,
            @Size(max = 64) String academicYear
    ) {}

    public record EnrollStudentRequest(@Valid @NotBlank String studentId,
                                       @NotBlank String classId,
                                       @Size(max = 64) String academicYear) {}

    public record BulkEnrollRequest(
            @NotEmpty @Size(max = 500) List<@Valid EnrollmentItem> items
    ) {}
}
