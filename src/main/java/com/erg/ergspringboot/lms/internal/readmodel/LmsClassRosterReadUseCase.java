package com.erg.ergspringboot.lms.internal.readmodel;

import com.erg.ergspringboot.common.response.lms.LmsClassWorkspaceResponses.ClassRosterResponse;
import com.erg.ergspringboot.common.response.lms.LmsClassWorkspaceResponses.StudentRosterItemResponse;
import com.erg.ergspringboot.lms.persistence.ClassRosterRepository;
import com.erg.ergspringboot.lms.persistence.ClassStudentScoreRepository;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.projection.ClassStudentScoreProjection;
import com.erg.ergspringboot.lms.persistence.projection.StudentRosterProjection;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Students of many classes in one request (erg-system#641). The assign and group screens used to open one class
 * workspace per class at once, each with its score and risk sums, which could take every database connection.
 */
@Service
class LmsClassRosterReadUseCase {

    private final ClassroomRepository classrooms;
    private final ClassRosterRepository rosters;
    private final ClassStudentScoreRepository scores;

    LmsClassRosterReadUseCase(ClassroomRepository classrooms, ClassRosterRepository rosters, ClassStudentScoreRepository scores) {
        this.classrooms = classrooms;
        this.rosters = rosters;
        this.scores = scores;
    }

    @Transactional(value = "postgresTransactionManager", readOnly = true)
    List<Classroom> classes(String tenantId, Collection<String> classIds) {
        return classrooms.findByTenantIdAndIdIn(tenantId, classIds);
    }

    /** {@code classes} are already authorized. Scores stay one statement per class, one after another on one connection. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    List<ClassRosterResponse> rosters(String tenantId, List<Classroom> classes, boolean progress, boolean withScores) {
        if (classes.isEmpty()) return List.of();
        Map<String, List<StudentRosterProjection>> byClass = rosters
                .findRosters(tenantId, classes.stream().map(Classroom::getId).toList(), progress).stream()
                .collect(Collectors.groupingBy(StudentRosterProjection::academicClassId));
        return classes.stream().map(classroom -> {
            List<StudentRosterProjection> students = byClass.getOrDefault(classroom.getId(), List.of());
            Map<String, ClassStudentScoreProjection> perStudent = new HashMap<>();
            if (progress && withScores) {
                scores.summarizeClassStudentScores(tenantId, classroom.getId(), students.stream().map(StudentRosterProjection::id).toList())
                        .forEach(score -> perStudent.put(score.studentId(), score));
            }
            return new ClassRosterResponse(classroom.getId(), classroom.getSchoolId(), classroom.getName(), classroom.getGrade(),
                    students.stream().map(student -> item(student, perStudent.get(student.id()))).toList());
        }).toList();
    }

    static StudentRosterItemResponse item(StudentRosterProjection student, ClassStudentScoreProjection score) {
        return new StudentRosterItemResponse(student.id(), student.schoolId(), student.academicClassId(), student.studentCode(),
                student.fullName(), student.username(), student.authUserId(), student.email(), student.status(), student.updatedAt(),
                score == null || score.averagePercent() == null ? null : (int) Math.max(0, Math.min(100, Math.round(score.averagePercent()))),
                score == null || score.completedAssignmentCount() == null ? null : Math.toIntExact(score.completedAssignmentCount()),
                student.currentAssignmentTitle(), student.currentAttemptStatus(), student.loginDisabled(),
                student.withdrawalRequestedAt(), student.withdrawalReason());
    }
}
