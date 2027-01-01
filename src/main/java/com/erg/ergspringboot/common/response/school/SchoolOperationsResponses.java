package com.erg.ergspringboot.common.response.school;

import com.erg.ergspringboot.common.response.school.SchoolResponses.AcademicYearResponse;
import com.erg.ergspringboot.common.response.school.SchoolResponses.GradeResponse;
import java.util.List;

public final class SchoolOperationsResponses {
    private SchoolOperationsResponses() {}

    public record SchoolDirectoryWorkspace(
            List<SchoolDirectoryItem> items, int page, int size, long totalItems,
            int totalPages, boolean hasNext, boolean hasPrevious
    ) {}

    public record SchoolDirectoryItem(
            String id, String name, String slug, String schoolType, String status, String district,
            String academicYear, long classCount, long scheduledClassCount, long studentCount, long version, boolean hasLocation
    ) {}

    public record SchoolOperationsWorkspace(
            SchoolOperationsProfile school, SchoolOperationsSummary summary,
            List<AcademicYearResponse> academicYears, List<GradeResponse> grades,
            List<SchoolClass> classes, List<SchoolStudent> students, List<SchoolSubject> subjects,
            SchoolOperationsPermissions permissions
    ) {}

    public record SchoolOperationsProfile(
            String id, String name, String slug, String schoolType, String status,
            String address, String district, String principalName, String contactPhone,
            String contactEmail, String currentAcademicYearId, long version, SchoolResponses.SchoolLocation location
    ) {}

    /** averageScore: on the 0–1000 scale of the class score board (not a percent), null when no student has a score. */
    public record SchoolOperationsSummary(
            long classCount, long activeClassCount, long studentCount, int gradeCount,
            SchoolStudentStats students, long scoredStudentCount, Double averageScore
    ) {}

    /** status counts of a school's students (or of a filtered slice); "assigned" = in a class that has subjects. */
    public record SchoolStudentStats(long total, long atRisk, long studying, long profileComplete, long assigned) {}

    /** studentDefaultPassword is null unless the caller may manage students (account-list export). */
    public record SchoolStudentPage(
            List<SchoolStudent> items, int page, int size, long totalItems, int totalPages,
            boolean hasNext, boolean hasPrevious, SchoolStudentStats stats, String studentDefaultPassword
    ) {
        public SchoolStudentPage withStudentDefaultPassword(String password) {
            return new SchoolStudentPage(items, page, size, totalItems, totalPages, hasNext, hasPrevious, stats, password);
        }

        /** The record's default toString would put the shared password into logs. */
        @Override
        public String toString() {
            return "SchoolStudentPage[page=" + page + ", size=" + size + ", totalItems=" + totalItems + "]";
        }
    }

    /** What the admin home and the audience picker need of a school; {@code assignedStudentCount}: in a class that has a subject. */
    public record SchoolOverview(String id, long studentCount, long assignedStudentCount, List<String> grades,
            List<SchoolOverviewClass> classes) {}

    /** {@code homeroomTeacher}: as in {@link SchoolClass}. */
    public record SchoolOverviewClass(String id, String name, String grade, String homeroomTeacher) {}

    public record SchoolClass(String id, String name, String grade, String homeroomTeacher, long studentCount, String status,
            String version) {}

    public record SchoolStudent(
            String id, String code, String fullName, String birthDate, String grade, String className,
            String guardianPhone, List<String> subjectIds, String status, Double averageScore, String username,
            String classId, String version,
            /** A teacher reported that the student left and the office has not decided: when, why and who. */
            String withdrawalRequestedAt, String withdrawalReason, String withdrawalRequestedByName
    ) {
        public SchoolStudent(String id, String code, String fullName, String birthDate, String grade, String className,
                String guardianPhone, List<String> subjectIds, String status, Double averageScore, String username,
                String classId, String version) {
            this(id, code, fullName, birthDate, grade, className, guardianPhone, subjectIds, status, averageScore, username,
                    classId, version, null, null, null);
        }
    }

    public record SchoolSubject(String id, String name, String code, long studentCount, int teacherCount) {}

    public record SchoolOperationsPermissions(
            boolean canCreateSchool, boolean canUpdateSchool, boolean canArchiveSchool, boolean canManageClasses
    ) {}
}
