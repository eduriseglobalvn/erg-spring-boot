package com.erg.ergspringboot.lms.internal.core;

import static com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.*;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.persistence.ClassTeacher;
import com.erg.ergspringboot.lms.persistence.ClassTeacherRepository;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.PrincipalCache;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import com.erg.ergspringboot.users.persistence.UserActivity;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Gán lớp phụ trách": which teachers are in charge of a school's classes. The link is a teaching-scope source of
 * its own (see ClassroomRepository.findTeacherClassOptions), so the teacher gets the school and the classes with no
 * timetable. Tenant and school come from {@link UserAccessContext}; the payload cannot widen them.
 */
@Service
public class ClassTeacherService {

    private final ClassroomRepository classrooms;
    private final ClassTeacherRepository links;
    private final EducationUnitRepository schools;
    private final UserDirectoryPort users;
    private final UserActivityRepository activities;
    private final PrincipalCache principals;
    private final LmsOperationalScopeGuard guard;

    ClassTeacherService(ClassroomRepository classrooms, ClassTeacherRepository links, StudentRepository students,
                        EducationUnitRepository schools, UserDirectoryPort users, UserActivityRepository activities,
                        PrincipalCache principals) {
        this.classrooms = classrooms;
        this.links = links;
        this.schools = schools;
        this.users = users;
        this.activities = activities;
        this.principals = principals;
        this.guard = new LmsOperationalScopeGuard(classrooms, students, schools);
    }

    @Transactional(readOnly = true)
    public SchoolClassTeachers read(String schoolId, UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        guard.school(access, schoolId);
        List<ClassTeacher> assigned = schoolLinks(access.tenantId(), schoolClassIds(access.tenantId(), schoolId));
        List<UserAccountProjection> candidates = users.findCalendarTeachersByTenant(access.tenantId());
        Map<String, String> names = candidates.stream()
                .collect(Collectors.toMap(UserAccountProjection::id, UserAccountProjection::displayName, (a, b) -> a));
        // A teacher who lost the teacher role keeps the link until a manager removes it; still show the name.
        Set<String> missing = assigned.stream().map(ClassTeacher::getTeacherUserId)
                .filter(id -> !names.containsKey(id)).collect(Collectors.toSet());
        if (!missing.isEmpty()) {
            users.findByTenantIdAndIds(access.tenantId(), missing).forEach(user -> names.put(user.id(), user.displayName()));
        }
        return new SchoolClassTeachers(
                assigned.stream().map(link -> new ClassTeacherAssignment(link.getAcademicClassId(), link.getTeacherUserId(),
                        names.getOrDefault(link.getTeacherUserId(), link.getTeacherUserId()))).toList(),
                candidates.stream().map(user -> new TeacherCandidate(user.id(), user.displayName(), user.email())).toList(),
                teacherSchools(access));
    }

    /** Every (teacher, school) pair with the class names, over the whole tenant but only for schools the caller may see. */
    private List<TeacherSchool> teacherSchools(UserAccessContext access) {
        String tenantId = access.tenantId();
        List<ClassTeacher> all = links.findByTenantId(tenantId);
        if (all.isEmpty()) return List.of();
        Map<String, Classroom> classes = classrooms.findByTenantIdAndIdIn(tenantId,
                        all.stream().map(ClassTeacher::getAcademicClassId).collect(Collectors.toSet())).stream()
                .filter(classroom -> classroom.getSchoolId() != null && access.canAccessEducationUnit(classroom.getSchoolId()))
                .collect(Collectors.toMap(Classroom::getId, Function.identity(), (a, b) -> a));
        Map<String, String> schoolNames = schools.findByIdInOrderByNameAsc(
                        classes.values().stream().map(Classroom::getSchoolId).collect(Collectors.toSet())).stream()
                .filter(school -> tenantId.equals(school.getTenantId()))
                .collect(Collectors.toMap(EducationUnit::getId, EducationUnit::getName, (a, b) -> a, LinkedHashMap::new));
        // teacher -> school -> class names, schools in name order
        Map<String, Map<String, List<String>>> grouped = new LinkedHashMap<>();
        for (ClassTeacher link : all) {
            Classroom classroom = classes.get(link.getAcademicClassId());
            if (classroom == null || !schoolNames.containsKey(classroom.getSchoolId())) continue;
            grouped.computeIfAbsent(link.getTeacherUserId(), key -> new LinkedHashMap<>())
                    .computeIfAbsent(classroom.getSchoolId(), key -> new ArrayList<>()).add(classroom.getName());
        }
        List<TeacherSchool> result = new ArrayList<>();
        grouped.forEach((teacherId, bySchool) -> schoolNames.forEach((schoolId, name) -> {
            List<String> names = bySchool.get(schoolId);
            if (names != null) result.add(new TeacherSchool(teacherId, schoolId, name, names.stream().sorted().toList()));
        }));
        return result;
    }

    /** Replaces the classes of this school the teacher is in charge of; the teacher's classes in other schools stay. */
    @Transactional
    @CacheEvict(cacheNames = "lcmsSchoolOperationsV2", allEntries = true) // its class list names the teachers in charge
    public List<String> replace(String schoolId, String teacherUserId, List<String> classIds, UserAccessContext access) {
        guard.assertSchool(access, schoolId);
        guard.school(access, schoolId);
        if (teacherUserId == null || teacherUserId.isBlank()) throw new BadRequestException("Teacher is required.");
        String tenantId = access.tenantId();
        Set<String> schoolClassIds = schoolClassIds(tenantId, schoolId);
        Set<String> requested = classIds == null ? Set.of() : new LinkedHashSet<>(classIds);
        if (!schoolClassIds.containsAll(requested)) {
            throw new BadRequestException("Class does not belong to the requested school.");
        }
        // Removing must stay possible after the account stops being a teacher; adding needs an active teacher account.
        // shortcut: scans the tenant's teacher list (hundreds at most); add a by-id port query if a tenant outgrows it.
        if (!requested.isEmpty() && users.findCalendarTeachersByTenant(tenantId).stream()
                .noneMatch(user -> teacherUserId.equals(user.id()))) {
            throw new BadRequestException("User is not an active teacher of this organisation.");
        }
        Map<String, ClassTeacher> current = schoolLinks(tenantId, schoolClassIds).stream()
                .filter(link -> teacherUserId.equals(link.getTeacherUserId()))
                .collect(Collectors.toMap(ClassTeacher::getAcademicClassId, Function.identity(), (a, b) -> a));
        links.deleteAll(current.values().stream().filter(link -> !requested.contains(link.getAcademicClassId())).toList());
        links.saveAll(requested.stream().filter(classId -> !current.containsKey(classId))
                .map(classId -> new ClassTeacher(tenantId, classId, teacherUserId)).toList());
        audit(access, teacherUserId, schoolId, requested);
        principals.evictUser(teacherUserId); // the teacher's class scope is cached with the principal
        return List.copyOf(requested);
    }

    private Set<String> schoolClassIds(String tenantId, String schoolId) {
        return classrooms.findByTenantIdAndSchoolIdOrderByNameAsc(tenantId, schoolId).stream()
                .map(Classroom::getId).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private List<ClassTeacher> schoolLinks(String tenantId, Set<String> classIds) {
        return classIds.isEmpty() ? List.of() : links.findByTenantIdAndAcademicClassIdIn(tenantId, classIds);
    }

    private void audit(UserAccessContext access, String teacherUserId, String schoolId, Set<String> classIds) {
        UserActivity activity = new UserActivity();
        activity.setId(IdGenerator.newId()); activity.setUserId(access.userId()); activity.setTenantId(access.tenantId());
        activity.setAction("LMS_CLASS_TEACHERS_REPLACED"); activity.setDescription("LMS operational mutation");
        activity.setMetadata(Map.of("schoolId", schoolId, "teacherUserId", teacherUserId, "classIds", List.copyOf(classIds)));
        activity.setCreatedAt(OffsetDateTime.now()); activities.save(activity);
    }
}
