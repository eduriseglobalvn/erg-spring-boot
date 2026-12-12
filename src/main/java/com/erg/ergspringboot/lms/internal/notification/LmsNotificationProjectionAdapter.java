package com.erg.ergspringboot.lms.internal.notification;

import com.erg.ergspringboot.lms.LmsNotificationProjection;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.persistence.AssignmentProgressCountRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentRecipient;
import com.erg.ergspringboot.lms.persistence.projection.AssignmentCountProjection;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.erg.ergspringboot.lms.persistence.AssignmentRecipientRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentRepository;
import com.erg.ergspringboot.lms.persistence.ClassTeacherRepository;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class LmsNotificationProjectionAdapter implements LmsNotificationProjection {

    private final AssignmentRepository assignments;
    private final AssignmentRecipientRepository recipients;
    private final StudentRepository students;
    private final AssignmentProgressCountRepository counts;
    private final ClassroomRepository classrooms;
    private final ClassTeacherRepository classTeachers;
    private final EducationUnitRepository schools;

    LmsNotificationProjectionAdapter(
            AssignmentRepository assignments,
            AssignmentRecipientRepository recipients,
            StudentRepository students,
            AssignmentProgressCountRepository counts,
            ClassroomRepository classrooms,
            ClassTeacherRepository classTeachers,
            EducationUnitRepository schools
    ) {
        this.assignments = assignments;
        this.recipients = recipients;
        this.students = students;
        this.counts = counts;
        this.classrooms = classrooms;
        this.classTeachers = classTeachers;
        this.schools = schools;
    }

    @Override
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public Optional<AssignmentAudience> assignmentAudience(String tenantId, String assignmentId) {
        return assignments.findByTenantIdAndId(tenantId, assignmentId).map(assignment -> new AssignmentAudience(
                assignment.getId(),
                assignment.getTitle(),
                assignment.getAcademicClassId(),
                assignment.getAssignedBy(),
                recipients.findByAssignmentId(assignmentId).stream()
                        .filter(recipient -> tenantId.equals(recipient.getTenantId()))
                        .map(AssignmentRecipient::getStudentUserId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList()));
    }

    @Override
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public Optional<AssignmentSummary> assignmentSummary(String tenantId, String assignmentId) {
        return assignments.findByTenantIdAndId(tenantId, assignmentId).map(assignment -> new AssignmentSummary(
                assignment.getId(), assignment.getTitle(), assignment.getAcademicClassId(), assignment.getAssignedBy()));
    }

    @Override
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public Optional<Submitter> submitter(String tenantId, String studentId, String classId) {
        return students.findByTenantIdAndId(tenantId, studentId).map(student -> {
            Classroom classroom = classroom(tenantId, classId != null ? classId : student.getAcademicClassId());
            String schoolName = classroom == null || classroom.getSchoolId() == null ? null
                    : schools.findByIdAndTenantId(classroom.getSchoolId(), tenantId).map(EducationUnit::getName).orElse(null);
            return new Submitter(student.getFullName(), student.getAuthUserId(),
                    classroom == null ? classId : classroom.getId(), classroom == null ? null : classroom.getName(), schoolName);
        });
    }

    @Override
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<String> classManagers(String tenantId, String classId) {
        Classroom classroom = classroom(tenantId, classId);
        if (classroom == null) return List.of();
        Set<String> managers = new LinkedHashSet<>();
        if (classroom.getHomeroomTeacherId() != null) managers.add(classroom.getHomeroomTeacherId());
        classTeachers.findByTenantIdAndAcademicClassIdIn(tenantId, List.of(classroom.getId()))
                .forEach(link -> managers.add(link.getTeacherUserId()));
        return List.copyOf(managers);
    }

    private Classroom classroom(String tenantId, String classId) {
        return classId == null ? null : classrooms.findByTenantIdAndId(tenantId, classId).orElse(null);
    }

    @Override
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<DueAssignment> openAssignmentsDueBetween(OffsetDateTime from, OffsetDateTime to) {
        return counts.findOpenDueBetween(from, to, LmsStatePolicy.visibleAssignmentStates()).stream()
                .map(row -> new DueAssignment(row.tenantId(), row.assignmentId(), row.title(), row.academicClassId(),
                        row.assignedBy()))
                .toList();
    }

    @Override
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public Map<String, HandIn> handIns(String tenantId, Collection<String> assignmentIds) {
        if (assignmentIds.isEmpty()) return Map.of();
        Map<String, Long> totals = new HashMap<>(byId(counts.countClassRosterRecipients(tenantId, assignmentIds)));
        totals.putAll(byId(counts.countSavedRecipients(tenantId, assignmentIds)));
        Map<String, Long> submitted = byId(counts.countSubmittedRecipients(tenantId, assignmentIds));
        Map<String, HandIn> result = new HashMap<>();
        totals.forEach((id, total) -> {
            if (total > 0) result.put(id, new HandIn(total, submitted.getOrDefault(id, 0L)));
        });
        return result;
    }

    private static Map<String, Long> byId(List<AssignmentCountProjection> rows) {
        Map<String, Long> byId = new HashMap<>();
        rows.forEach(row -> byId.put(row.assignmentId(), row.total() == null ? 0L : row.total()));
        return byId;
    }
}
