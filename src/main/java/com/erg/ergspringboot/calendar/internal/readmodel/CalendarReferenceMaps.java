package com.erg.ergspringboot.calendar.internal.readmodel;

import com.erg.ergspringboot.lms.LmsClassDirectory.ClassroomView;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.LevelView;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.SubjectView;
import com.erg.ergspringboot.users.EducationUnitView;
import com.erg.ergspringboot.users.UserAccountProjection;
import java.util.Map;

/**
 * Module-internal reference projection used while assembling Calendar read
 * models. It holds persistence entities, so it stays inside
 * {@code calendar.internal.readmodel} and must never appear on a public port.
 */
public record CalendarReferenceMaps(
        Map<String, EducationUnitView> schoolMap,
        Map<String, ClassroomView> classMap,
        Map<String, SubjectView> subjectMap,
        Map<String, LevelView> levelMap,
        Map<String, UserAccountProjection> userMap,
        Map<String, String> teacherColorKeyMap
) { }
