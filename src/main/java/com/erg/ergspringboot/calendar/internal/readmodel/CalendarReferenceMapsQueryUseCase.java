package com.erg.ergspringboot.calendar.internal.readmodel;

import com.erg.ergspringboot.calendar.persistence.CalendarEvent;
import com.erg.ergspringboot.calendar.persistence.CalendarEventTeacher;
import com.erg.ergspringboot.users.EducationUnitView;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import com.erg.ergspringboot.lms.LmsClassDirectory.ClassroomView;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.LevelView;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.SubjectView;
import com.erg.ergspringboot.lms.LmsClassDirectory;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory;
import com.erg.ergspringboot.users.EducationUnitDirectory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Batch-loads reference entities required to assemble Calendar workspace responses. */
public final class CalendarReferenceMapsQueryUseCase {

    private final EducationUnitDirectory schools;
    private final LmsClassDirectory classes;
    private final CurriculumCatalogDirectory.Subjects subjects;
    private final CurriculumCatalogDirectory.Levels levels;
    private final UserDirectoryPort users;

    public CalendarReferenceMapsQueryUseCase(
            EducationUnitDirectory schools,
            LmsClassDirectory classes,
            CurriculumCatalogDirectory.Subjects subjects,
            CurriculumCatalogDirectory.Levels levels,
            UserDirectoryPort users) {
        this.schools = schools;
        this.classes = classes;
        this.subjects = subjects;
        this.levels = levels;
        this.users = users;
    }

    public CalendarReferenceMaps load(
            String tenantId,
            List<String> schoolIds,
            List<CalendarEvent> events,
            List<CalendarEventTeacher> assignments) {
        Set<String> schoolIdSet = new HashSet<>();
        Set<String> classIdSet = new HashSet<>();
        Set<String> subjectIdSet = new HashSet<>();
        Set<String> levelIdSet = new HashSet<>();
        Set<String> userIdSet = new HashSet<>();
        for (CalendarEvent event : events) {
            if (event.getSchoolId() != null) schoolIdSet.add(event.getSchoolId());
            if (event.getAcademicClassId() != null) classIdSet.add(event.getAcademicClassId());
            if (event.getSubjectId() != null) subjectIdSet.add(event.getSubjectId());
            if (event.getLevelId() != null) levelIdSet.add(event.getLevelId());
        }
        for (CalendarEventTeacher assignment : assignments == null
                ? List.<CalendarEventTeacher>of() : assignments) {
            if (assignment.getTeacherUserId() != null) userIdSet.add(assignment.getTeacherUserId());
        }
        List<String> allSchoolIds = new ArrayList<>(schoolIdSet);
        if (schoolIds != null) {
            for (String schoolId : schoolIds) {
                if (!schoolIdSet.contains(schoolId)) allSchoolIds.add(schoolId);
            }
        }
        return new CalendarReferenceMaps(
                allSchoolIds.isEmpty() ? Map.of() : schools.findByIdInOrderByNameAsc(allSchoolIds).stream()
                        .collect(Collectors.toMap(EducationUnitView::id, Function.identity())),
                classIdSet.isEmpty() ? Map.of() : classes.findAllById(classIdSet).stream()
                        .collect(Collectors.toMap(ClassroomView::id, Function.identity())),
                subjectIdSet.isEmpty() ? Map.of() : subjects.findAllById(subjectIdSet).stream()
                        .collect(Collectors.toMap(SubjectView::id, Function.identity())),
                levelIdSet.isEmpty() ? Map.of() : levels.findAllById(levelIdSet).stream()
                        .collect(Collectors.toMap(LevelView::id, Function.identity())),
                userIdSet.isEmpty() ? Map.of() : users.findAllById(userIdSet).stream()
                        .collect(Collectors.toMap(UserAccountProjection::id, Function.identity())),
                Map.of());
    }
}
