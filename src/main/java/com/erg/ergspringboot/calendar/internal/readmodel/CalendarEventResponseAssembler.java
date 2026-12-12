package com.erg.ergspringboot.calendar.internal.readmodel;

import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarColorGroupResponse;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarEventResponse;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarTeacherAssignmentResponse;
import com.erg.ergspringboot.calendar.persistence.CalendarEvent;
import com.erg.ergspringboot.calendar.persistence.CalendarEventTeacher;
import com.erg.ergspringboot.lms.LmsClassDirectory.ClassroomView;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.LevelView;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.SubjectView;
import com.erg.ergspringboot.users.EducationUnitView;
import com.erg.ergspringboot.users.UserAccountProjection;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Service;

/** Converts Calendar event aggregates to the stable API response contract. */
@Service
public class CalendarEventResponseAssembler {

    private static final java.time.ZoneId ZONE = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final List<String> COLOR_KEYS = List.of(
            "blue", "green", "orange", "purple", "red", "teal", "pink", "indigo");

    public CalendarEventResponse response(
            CalendarEvent event,
            List<CalendarEventTeacher> teachers,
            CalendarReferenceMaps references) {
        List<CalendarTeacherAssignmentResponse> teacherResponses = teachers.stream()
                .map(teacher -> new CalendarTeacherAssignmentResponse(
                        teacher.getTeacherUserId(),
                        teacher.getDisplayNameSnapshot() != null
                                ? teacher.getDisplayNameSnapshot()
                                : teacherName(teacher.getTeacherUserId(), references),
                        teacher.getRole(),
                        teacher.getColorKey()))
                .toList();
        return new CalendarEventResponse(
                event.getId(), event.getBatchId(), event.getTitle(),
                event.getStartAt() != null ? event.getStartAt().toString() : null,
                event.getEndAt() != null ? event.getEndAt().toString() : null,
                event.getStartAt() != null ? localStart(event).toLocalDate().toString() : null,
                event.getStartAt() != null ? localStart(event).toLocalTime().format(HH_MM) : null,
                event.getEndAt() != null
                        ? event.getEndAt().atZoneSameInstant(ZONE).toLocalTime().format(HH_MM) : null,
                event.getSchoolId(), schoolName(event.getSchoolId(), references),
                event.getAcademicClassId(), className(event.getAcademicClassId(), references),
                event.getSubjectId(), subjectName(event.getSubjectId(), references),
                event.getLevelId(), levelName(event.getLevelId(), references),
                event.getRoomId(), event.getRoomName(),
                event.getPeriodStart() != null ? event.getPeriodStart() : 0,
                event.getPeriodCount() != null ? event.getPeriodCount() : 0,
                teacherResponses, event.getStatus(), event.getNote(), colorGroup(event.getSubjectId()), null, null, null,
                event.getRecordVersion() == null ? 0 : event.getRecordVersion().intValue());
    }

    // shortcut: fixed Vietnam zone, not read from tenant config; upgrade when a tenant outside UTC+7 exists.
    private static java.time.ZonedDateTime localStart(CalendarEvent event) {
        return event.getStartAt().atZoneSameInstant(ZONE);
    }

    private String schoolName(String id, CalendarReferenceMaps references) {
        EducationUnitView value = id == null ? null : references.schoolMap().get(id);
        return value == null ? null : value.name();
    }

    private String className(String id, CalendarReferenceMaps references) {
        ClassroomView value = id == null ? null : references.classMap().get(id);
        return value == null ? null : value.name();
    }

    private String subjectName(String id, CalendarReferenceMaps references) {
        SubjectView value = id == null ? null : references.subjectMap().get(id);
        return value == null ? null : value.name();
    }

    private String levelName(String id, CalendarReferenceMaps references) {
        LevelView value = id == null ? null : references.levelMap().get(id);
        return value == null ? null : value.name();
    }

    private String teacherName(String id, CalendarReferenceMaps references) {
        UserAccountProjection value = id == null ? null : references.userMap().get(id);
        return value == null ? null : value.fullName();
    }

    private CalendarColorGroupResponse colorGroup(String subjectId) {
        if (subjectId == null) return new CalendarColorGroupResponse("default", null, "subject");
        int index = Math.abs(subjectId.hashCode()) % COLOR_KEYS.size();
        return new CalendarColorGroupResponse(COLOR_KEYS.get(index), null, "subject");
    }
}
