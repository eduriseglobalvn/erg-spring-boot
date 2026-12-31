package com.erg.ergspringboot.school.internal.read;

import com.erg.ergspringboot.school.SchoolLocationStore;

import static com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.*;
import static com.erg.ergspringboot.common.response.school.SchoolResponses.*;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.school.persistence.SchoolAcademicYear;
import com.erg.ergspringboot.school.persistence.SchoolGrade;
import com.erg.ergspringboot.school.persistence.SchoolOperationalProfile;
import com.erg.ergspringboot.lms.persistence.ClassTeacher;
import com.erg.ergspringboot.lms.persistence.ClassTeacherRepository;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.curriculum.persistence.CurriculumClassSubjectAllocation;
import com.erg.ergspringboot.curriculum.persistence.CurriculumClassSubjectAllocationRepository;
import com.erg.ergspringboot.curriculum.persistence.CurriculumSubject;
import com.erg.ergspringboot.curriculum.persistence.CurriculumSubjectRepository;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.lms.persistence.projection.SchoolStudentStatsProjection;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.school.persistence.SchoolAcademicYearRepository;
import com.erg.ergspringboot.school.persistence.SchoolGradeRepository;
import com.erg.ergspringboot.school.persistence.SchoolOperationalProfileRepository;
import com.erg.ergspringboot.school.persistence.SchoolOperationsReadRepository;
import com.erg.ergspringboot.school.persistence.projection.SchoolDirectoryRowProjection;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SchoolOperationsReadService {
    private static final int MAX_STUDENT_PAGE_SIZE = 200;
    private static final int MAX_WORKSPACE_CLASSES = 500;
    private static final int MAX_WORKSPACE_SUBJECTS = 500;
    private final SchoolOperationsReadRepository readRepository;
    private final EducationUnitRepository unitRepository;
    private final SchoolOperationalProfileRepository profileRepository;
    private final SchoolAcademicYearRepository yearRepository;
    private final SchoolGradeRepository gradeRepository;
    private final ClassroomRepository classroomRepository;
    private final StudentRepository studentRepository;
    private final CurriculumSubjectRepository subjectRepository;
    private final CurriculumClassSubjectAllocationRepository allocationRepository;
    private final ClassTeacherRepository classTeacherRepository;
    private final UserDirectoryPort users;
    private final SchoolLocationStore locations;

    public SchoolOperationsReadService(SchoolOperationsReadRepository readRepository, EducationUnitRepository unitRepository,
            SchoolOperationalProfileRepository profileRepository, SchoolAcademicYearRepository yearRepository,
            SchoolGradeRepository gradeRepository, ClassroomRepository classroomRepository, StudentRepository studentRepository,
            CurriculumSubjectRepository subjectRepository,
            CurriculumClassSubjectAllocationRepository allocationRepository,
            ClassTeacherRepository classTeacherRepository, UserDirectoryPort users, SchoolLocationStore locations) {
        this.locations = locations;
        this.readRepository = readRepository; this.unitRepository = unitRepository; this.profileRepository = profileRepository;
        this.yearRepository = yearRepository; this.gradeRepository = gradeRepository;
        this.classroomRepository = classroomRepository; this.studentRepository = studentRepository;
        this.subjectRepository = subjectRepository;
        this.allocationRepository = allocationRepository;
        this.classTeacherRepository = classTeacherRepository; this.users = users;
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "lcmsSchoolDirectoryV2", key = "{#tenantId, #schoolIds, #allScope, #search, #status, #schoolType, #page, #size}")
    public SchoolDirectoryWorkspace directory(String tenantId, Collection<String> schoolIds, boolean allScope,
            String search, String status, String schoolType, Integer page, Integer size) {
        int safePage = page == null ? 0 : Math.max(0, page);
        int safeSize = size == null ? 20 : Math.max(1, Math.min(100, size));
        Collection<String> safeIds = schoolIds == null || schoolIds.isEmpty() ? List.of("__none__") : schoolIds;
        Page<SchoolDirectoryRowProjection> result = readRepository.findDirectory(
                tenantId, safeIds, allScope, lower(search), lower(status), upper(schoolType), PageRequest.of(safePage, safeSize));
        java.util.Set<String> located = locations.located(tenantId, result.getContent().stream().map(SchoolDirectoryRowProjection::getId).toList());
        return new SchoolDirectoryWorkspace(result.getContent().stream().map(row -> directoryItem(row, located)).toList(),
                safePage, safeSize, result.getTotalElements(), result.getTotalPages(), result.hasNext(), result.hasPrevious());
    }

    /** Every school of the caller's scope in a fixed number of statements, however many schools there are. */
    @Transactional(readOnly = true)
    public List<SchoolOverview> overviews(String tenantId, Collection<String> schoolIds, boolean allScope) {
        List<String> ids = profileRepository.findByTenantIdOrderBySchoolIdAsc(tenantId).stream()
                .map(SchoolOperationalProfile::getSchoolId)
                .filter(id -> allScope || (schoolIds != null && schoolIds.contains(id))).toList();
        if (ids.isEmpty()) return List.of();
        List<Classroom> classrooms = classroomRepository.findByTenantIdAndSchoolIdInOrderByNameAsc(tenantId, ids).stream()
                .filter(classroom -> !"archived".equalsIgnoreCase(classroom.getStatus())).toList();
        Map<String, String> teachers = teacherNamesByClass(tenantId, classrooms);
        Map<String, List<SchoolOverviewClass>> classes = classrooms.stream().collect(Collectors.groupingBy(Classroom::getSchoolId,
                Collectors.mapping(c -> new SchoolOverviewClass(c.getId(), c.getName(), c.getGrade(), teachers.get(c.getId())),
                        Collectors.toList())));
        Map<String, List<String>> grades = gradeRepository.currentGradeCodes(tenantId, ids).stream().collect(Collectors.groupingBy(
                row -> (String) row[0], Collectors.mapping(row -> (String) row[1], Collectors.toList())));
        Map<String, Object[]> students = readRepository.countStudentsBySchool(tenantId, ids).stream()
                .collect(Collectors.toMap(row -> (String) row[0], Function.identity()));
        Object[] none = {null, 0L, 0L};
        return ids.stream().map(id -> {
            Object[] counts = students.getOrDefault(id, none);
            return new SchoolOverview(id, value((Number) counts[1]), value((Number) counts[2]),
                    grades.getOrDefault(id, List.of()), classes.getOrDefault(id, List.of()));
        }).toList();
    }

    @Transactional(readOnly = true)
    public SchoolOperationsWorkspace operations(String tenantId, String schoolId,
            boolean canCreate, boolean canUpdate, boolean canArchive, boolean canManageClasses) {
        return operations(tenantId, schoolId, canCreate, canUpdate, canArchive, canManageClasses,
                java.util.Set.of("academicYears", "grades", "classes", "students", "subjects"));
    }

    @Transactional(readOnly = true)
    @Cacheable(
            cacheNames = "lcmsSchoolOperationsV2",
            sync = true,
            key = "{#tenantId, #schoolId, #canCreate, #canUpdate, #canArchive, #canManageClasses, #selectedFields}"
    )
    public SchoolOperationsWorkspace operations(String tenantId, String schoolId,
            boolean canCreate, boolean canUpdate, boolean canArchive, boolean canManageClasses,
            java.util.Set<String> selectedFields) {
        EducationUnit unit = unitRepository.findByIdAndTenantId(schoolId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("School not found."));
        SchoolOperationalProfile profile = profileRepository.findBySchoolIdAndTenantId(schoolId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("School operational profile not found."));
        java.util.Set<String> selected = selectedFields == null ? java.util.Set.of() : selectedFields;
        boolean includeYears = selected.contains("academicYears");
        boolean includeGrades = selected.contains("grades");
        boolean includeClasses = selected.contains("classes");
        boolean includeSubjects = selected.contains("subjects");
        List<SchoolAcademicYear> years = includeYears
                ? yearRepository.findByTenantIdAndSchoolIdOrderByStartYearDesc(tenantId, schoolId) : List.of();
        List<SchoolGrade> grades = profile.getCurrentAcademicYearId() == null ? List.of()
                : includeGrades ? gradeRepository.findByTenantIdAndSchoolIdAndAcademicYearIdOrderBySortOrderAsc(
                        tenantId, schoolId, profile.getCurrentAcademicYearId()) : List.of();
        List<Classroom> classrooms = includeClasses
                ? bounded(classroomRepository.findByTenantIdAndSchoolIdOrderByNameAsc(
                        tenantId, schoolId, PageRequest.of(0, MAX_WORKSPACE_CLASSES + 1)),
                        MAX_WORKSPACE_CLASSES, "classes")
                : List.of();
        Map<String, List<String>> subjectIdsByClass = subjectIdsByClass(tenantId, schoolId);
        List<CurriculumSubject> subjects = includeSubjects ? bounded(subjectRepository.findAllById(subjectIdsByClass.values().stream()
                        .flatMap(List::stream).distinct().toList()).stream()
                        .filter(subject -> tenantId.equals(subject.getTenantId()))
                        .sorted(java.util.Comparator.comparing(CurriculumSubject::getName)).toList(),
                MAX_WORKSPACE_SUBJECTS, "subjects") : List.of();
        long activeClasses = includeClasses
                ? classrooms.stream().filter(item -> "active".equalsIgnoreCase(item.getStatus())).count()
                : classroomRepository.countByTenantIdAndSchoolIdAndStatusIgnoreCase(tenantId, schoolId, "active");
        long classCount = includeClasses ? classrooms.size() : classroomRepository.countByTenantIdAndSchoolId(tenantId, schoolId);
        long gradeCount = includeGrades ? grades.size()
                : profile.getCurrentAcademicYearId() == null ? 0
                : gradeRepository.countByTenantIdAndSchoolIdAndAcademicYearId(
                        tenantId, schoolId, profile.getCurrentAcademicYearId());
        // Counts come from SQL so a school of any size never loads its students here; the list is paged by students().
        SchoolStudentStats studentStats = studentStats(studentRepository.summarizeSchoolStudents(
                tenantId, schoolId, null, null, null, null, assignedClassIds(subjectIdsByClass)));
        Object[] score = studentRepository.scoreSchoolStudents(tenantId, schoolId).getFirst();
        Map<String, Long> studentsByClass = includeClasses || includeSubjects
                ? studentRepository.countSchoolStudentsByClass(tenantId, schoolId).stream()
                        .collect(Collectors.toMap(row -> (String) row[0], row -> ((Number) row[1]).longValue()))
                : Map.of();
        Map<String, String> teachersByClass = teacherNamesByClass(tenantId, classrooms);
        Map<String, Long> studentsBySubject = new java.util.HashMap<>();
        subjectIdsByClass.forEach((classId, subjectIds) -> subjectIds.forEach(subjectId ->
                studentsBySubject.merge(subjectId, studentsByClass.getOrDefault(classId, 0L), Long::sum)));
        return new SchoolOperationsWorkspace(
                new SchoolOperationsProfile(unit.getId(), unit.getName(), unit.getSlug(), profile.getSchoolType(),
                        profile.getOnboardingStatus(), profile.getAddress(), profile.getDistrict(), profile.getPrincipalName(),
                        profile.getContactPhone(), profile.getContactEmail(), profile.getCurrentAcademicYearId(), profile.getVersion(),
                        locations.main(tenantId, schoolId).orElse(null)),
                new SchoolOperationsSummary(classCount, activeClasses, studentStats.total(), Math.toIntExact(gradeCount),
                        studentStats, value((Number) score[0]), score[1] == null ? null : ((Number) score[1]).doubleValue()),
                years.stream().map(this::yearResponse).toList(), grades.stream().map(this::gradeResponse).toList(),
                classrooms.stream().map(classroom -> classResponse(classroom, studentsByClass, teachersByClass)).toList(),
                List.of(),
                subjects.stream().map(subject -> subjectResponse(subject, studentsBySubject)).toList(),
                new SchoolOperationsPermissions(canCreate, canUpdate, canArchive, canManageClasses));
    }

    /** One page of a school's students, filtered in SQL; stats cover the whole filtered set, not just the page. */
    @Transactional(readOnly = true)
    public SchoolStudentPage students(String tenantId, String schoolId, String search, String grade, String className,
            String status, Integer page, Integer size) {
        int safePage = page == null ? 0 : Math.max(0, page);
        int safeSize = size == null ? 20 : Math.max(1, Math.min(MAX_STUDENT_PAGE_SIZE, size));
        String like = lower(search) == null ? null : "%" + lower(search) + "%";
        String safeGrade = trimmed(grade);
        String safeClassName = trimmed(className);
        String safeStatus = lower(status);
        Map<String, List<String>> subjectIdsByClass = subjectIdsByClass(tenantId, schoolId);
        Page<Student> result = studentRepository.findSchoolStudents(tenantId, schoolId, like, safeGrade, safeClassName,
                safeStatus, assignedClassIds(subjectIdsByClass), PageRequest.of(safePage, safeSize));
        Map<String, Classroom> classroomById = classroomRepository.findAllById(result.getContent().stream()
                        .map(Student::getAcademicClassId).filter(java.util.Objects::nonNull).distinct().toList()).stream()
                .filter(classroom -> tenantId.equals(classroom.getTenantId()))
                .collect(Collectors.toMap(Classroom::getId, Function.identity()));
        SchoolStudentStats stats = studentStats(studentRepository.summarizeSchoolStudents(tenantId, schoolId, like,
                safeGrade, safeClassName, safeStatus, assignedClassIds(subjectIdsByClass)));
        // Who reported each student of this page as having left, in one lookup.
        List<String> requesterIds = result.getContent().stream().map(Student::getWithdrawalRequestedBy)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<String, String> requesterNames = requesterIds.isEmpty() ? Map.of()
                : users.findByTenantIdAndIds(tenantId, requesterIds).stream()
                        .collect(Collectors.toMap(UserAccountProjection::id, UserAccountProjection::displayName, (a, b) -> a));
        Map<String, Double> averages = studentRepository.averageStudentScores(tenantId,
                        result.getContent().stream().map(Student::getId).toList()).stream()
                .collect(Collectors.toMap(row -> (String) row[0], row -> ((Number) row[1]).doubleValue()));
        return new SchoolStudentPage(
                result.getContent().stream().map(student -> studentResponse(student, classroomById, subjectIdsByClass, requesterNames, averages)).toList(),
                safePage, safeSize, result.getTotalElements(), result.getTotalPages(), result.hasNext(), result.hasPrevious(), stats, null);
    }

    // shortcut: allocations of every school year count; filter by the current year once years carry a "2026-2027" key.
    private Map<String, List<String>> subjectIdsByClass(String tenantId, String schoolId) {
        return allocationRepository.findByTenantIdAndSchoolIdOrderByAcademicClassIdAscSubjectIdAsc(tenantId, schoolId).stream()
                .collect(Collectors.groupingBy(CurriculumClassSubjectAllocation::getAcademicClassId,
                        Collectors.mapping(CurriculumClassSubjectAllocation::getSubjectId,
                                Collectors.collectingAndThen(Collectors.toList(), ids -> ids.stream().distinct().toList()))));
    }

    private Collection<String> assignedClassIds(Map<String, List<String>> subjectIdsByClass) {
        // An empty IN list is invalid SQL; a placeholder id matches no class.
        return subjectIdsByClass.isEmpty() ? List.of("__none__") : subjectIdsByClass.keySet();
    }

    private SchoolStudentStats studentStats(SchoolStudentStatsProjection row) {
        return new SchoolStudentStats(value(row.total()), value(row.atRisk()), value(row.studying()),
                value(row.profileComplete()), value(row.assigned()));
    }

    private SchoolDirectoryItem directoryItem(SchoolDirectoryRowProjection row, java.util.Set<String> located) {
        String academicYear = row.getAcademicYearStart() == null ? null : row.getAcademicYearStart() + "–" + row.getAcademicYearEnd();
        return new SchoolDirectoryItem(row.getId(), row.getName(), row.getSlug(), row.getSchoolType(), row.getStatus(),
                row.getDistrict(), academicYear, value(row.getClassCount()), value(row.getScheduledClassCount()),
                value(row.getStudentCount()), value(row.getVersion()), located.contains(row.getId()));
    }

    private AcademicYearResponse yearResponse(SchoolAcademicYear year) {
        return new AcademicYearResponse(year.getId(), year.getStartYear(), year.getEndYear(), year.getStartYear() + "–" + year.getEndYear(),
                year.getStatus(), year.getStartsOn(), year.getEndsOn(), year.getVersion());
    }

    private GradeResponse gradeResponse(SchoolGrade grade) {
        return new GradeResponse(grade.getId(), grade.getAcademicYearId(), grade.getGradeCode(), grade.getLabel(),
                grade.getSortOrder(), grade.getStatus(), grade.getSource());
    }

    /**
     * Class id → names of its teachers in charge ("Giáo viên phụ trách", ClassTeacher), or of the homeroom teacher
     * when the class has none. The same source as the teacher assignment screen, so both always agree; a class with
     * no teacher has no entry.
     */
    private Map<String, String> teacherNamesByClass(String tenantId, List<Classroom> classrooms) {
        if (classrooms.isEmpty()) return Map.of();
        Map<String, List<String>> teacherIdsByClass = classTeacherRepository.findByTenantIdAndAcademicClassIdIn(
                        tenantId, classrooms.stream().map(Classroom::getId).toList()).stream()
                .collect(Collectors.groupingBy(ClassTeacher::getAcademicClassId,
                        Collectors.mapping(ClassTeacher::getTeacherUserId, Collectors.toList())));
        for (Classroom classroom : classrooms) {
            String homeroom = classroom.getHomeroomTeacherId();
            if (homeroom != null && !homeroom.isBlank()) teacherIdsByClass.putIfAbsent(classroom.getId(), List.of(homeroom));
        }
        java.util.Set<String> teacherIds = teacherIdsByClass.values().stream().flatMap(List::stream).collect(Collectors.toSet());
        if (teacherIds.isEmpty()) return Map.of();
        Map<String, String> names = users.findByTenantIdAndIds(tenantId, teacherIds).stream()
                .collect(Collectors.toMap(UserAccountProjection::id, UserAccountProjection::displayName, (a, b) -> a));
        Map<String, String> result = new java.util.HashMap<>();
        teacherIdsByClass.forEach((classId, ids) -> {
            String joined = ids.stream().map(names::get).filter(java.util.Objects::nonNull).distinct().sorted()
                    .collect(Collectors.joining(", "));
            if (!joined.isEmpty()) result.put(classId, joined);
        });
        return result;
    }

    private SchoolClass classResponse(Classroom classroom, Map<String, Long> studentsByClass,
            Map<String, String> teachersByClass) {
        long count = studentsByClass.getOrDefault(classroom.getId(), 0L);
        return new SchoolClass(classroom.getId(), classroom.getName(), classroom.getGrade(),
                teachersByClass.get(classroom.getId()), count, classroom.getStatus(),
                classroom.getRecordVersion() == null ? null : classroom.getRecordVersion().toString());
    }

    private SchoolStudent studentResponse(Student student, Map<String, Classroom> classroomById,
            Map<String, List<String>> subjectIdsByClass, Map<String, String> requesterNames, Map<String, Double> averages) {
        Classroom classroom = classroomById.get(student.getAcademicClassId());
        List<String> subjectIds = student.getAcademicClassId() == null ? List.of()
                : subjectIdsByClass.getOrDefault(student.getAcademicClassId(), List.of());
        return new SchoolStudent(student.getId(), student.getStudentCode(), student.getFullName(),
                student.getBirthday() == null ? null : student.getBirthday().toLocalDate().toString(),
                classroom == null ? null : classroom.getGrade(), classroom == null ? null : classroom.getName(),
                student.getParentPhone(), subjectIds, student.getStatus(),
                averages.get(student.getId()),
                // Only a student with a login account has a username worth handing out.
                student.getAuthUserId() == null ? null : student.getUsername(), student.getAcademicClassId(),
                student.getRecordVersion() == null ? "0" : student.getRecordVersion().toString(),
                student.getWithdrawalRequestedAt() == null ? null : student.getWithdrawalRequestedAt().toString(),
                student.getWithdrawalReason(),
                student.getWithdrawalRequestedBy() == null ? null : requesterNames.get(student.getWithdrawalRequestedBy()));
    }

    private SchoolSubject subjectResponse(CurriculumSubject subject, Map<String, Long> studentsBySubject) {
        long count = studentsBySubject.getOrDefault(subject.getId(), 0L);
        return new SchoolSubject(subject.getId(), subject.getName(), subject.getCode(), count, 1);
    }

    private <T> List<T> bounded(List<T> rows, int maximum, String section) {
        if (rows.size() > maximum) {
            throw new BadRequestException("school operations " + section + " exceeds "
                    + String.format(Locale.ROOT, "%,d", maximum)
                    + " rows; use the paged API for this section");
        }
        return rows;
    }

    private String lower(String value) { return value == null || value.isBlank() ? null : value.trim().toLowerCase(Locale.ROOT); }
    private String trimmed(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private String upper(String value) { return value == null || value.isBlank() ? null : value.trim().toUpperCase(Locale.ROOT); }
    private long value(Number value) { return value == null ? 0 : value.longValue(); }
}
