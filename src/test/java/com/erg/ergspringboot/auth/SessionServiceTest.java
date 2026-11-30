package com.erg.ergspringboot.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.sessions.SessionResponses.SessionBootstrapResponse;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.authorization.Role;
import com.erg.ergspringboot.users.persistence.authorization.Permission;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.common.response.sessions.SessionResponses.SessionIdentityResponse;
import com.erg.ergspringboot.common.response.sessions.SessionResponses.SessionScopeResponse;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserPermissionOverrideRepository;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class SessionServiceTest {

    @Mock
    private AuthSessionRepository sessionRepository;
    @Mock
    private EducationUnitRepository educationUnitRepository;
    @Mock
    private ClassroomRepository classroomRepository;
    @Mock
    private UserPermissionOverrideRepository userPermissionOverrideRepository;
    @Mock
    private UserRoleAssignmentRepository userRoleAssignmentRepository;

    @Test
    void currentBootstrapLoadsOnlyTeacherManagedEducationUnitsForTeacher() {
        SessionService service = new SessionService(
                sessionRepository,
                educationUnitRepository,
                classroomRepository,
                userPermissionOverrideRepository,
                userRoleAssignmentRepository
        );
        User user = userWithRole("u-teacher", "teacher", "teacher.workspace.access");
        AuthSession session = new AuthSession();
        session.setUser(user);
        session.setSessionId("s1");
        session.setTenantId("erg");
        session.setExpiresAt(OffsetDateTime.now().plusHours(1));
        EducationUnit school = educationUnit("school-1", "THCS Binh An", "school", null);

        when(sessionRepository.findWithUserBySessionIdAndTenantId("s1", "erg")).thenReturn(Optional.of(session));
        when(classroomRepository.findTeacherManagedSchoolIds("erg", "u-teacher")).thenReturn(List.of("school-1"));
        when(educationUnitRepository.findByIdInOrderByNameAsc(any(Collection.class))).thenReturn(List.of(school));

        SessionBootstrapResponse response = service.currentBootstrap(
                "s1",
                "erg",
                new UserAccessContext("u-teacher", "erg", List.of(), List.of(), null, null)
        );

        assertThat(response.manageableUnits()).hasSize(1);
        assertThat(response.manageableUnits().getFirst().id()).isEqualTo("school-1");
        assertThat(response.portals()).containsExactly("lms");
        assertThat(response.workspaces()).containsExactly("TEACHER");
        assertThat(response.tenantId()).isEqualTo("erg");
        assertThat(response.lifecycle().status()).isEqualTo("ACTIVE");
        verify(educationUnitRepository, never()).findTop500ByOrderByNameAsc();
        verify(educationUnitRepository, never()).findByParentIdInOrderByNameAsc(any());
    }

    /** BUG-B-003: Phòng đào tạo manages every school of the organisation, without any access scope of its own. */
    @Test
    void currentBootstrapGivesPdtOperatorEverySchoolOfTheTenant() {
        SessionService service = new SessionService(sessionRepository, educationUnitRepository, classroomRepository,
                userPermissionOverrideRepository, userRoleAssignmentRepository);
        User user = userWithRole("u-pdt", "pdt_operator", "admin.workspace.access");
        AuthSession session = new AuthSession();
        session.setUser(user);
        session.setSessionId("s-pdt");
        session.setTenantId("erg");
        session.setExpiresAt(OffsetDateTime.now().plusHours(1));
        when(sessionRepository.findWithUserBySessionIdAndTenantId("s-pdt", "erg")).thenReturn(Optional.of(session));
        when(educationUnitRepository.findByTenantIdOrderByNameAsc(org.mockito.ArgumentMatchers.eq("erg"),
                any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(List.of(educationUnit("school-1", "THCS Binh An", "school", null),
                        educationUnit("school-2", "THCS Cat Lai", "school", null)));

        SessionBootstrapResponse response = service.currentBootstrap(
                "s-pdt", "erg", new UserAccessContext("u-pdt", "erg", List.of(), List.of(), null, null));

        assertThat(response.manageableUnits()).extracting(unit -> unit.id()).containsExactly("school-1", "school-2");
        assertThat(response.permissions().allUnits()).isTrue();
        assertThat(response.permissions().canAccessGlobalErg()).isFalse();
        verify(educationUnitRepository, never()).findTop500ByOrderByNameAsc();
    }

    @Test
    void currentBootstrapReturnsWildcardPortalForSystemSuperAdmin() {
        SessionService service = new SessionService(
                sessionRepository,
                educationUnitRepository,
                classroomRepository,
                userPermissionOverrideRepository,
                userRoleAssignmentRepository
        );
        User user = userWithRole("u-admin", "system.super_admin");
        Permission wildcard = new Permission();
        wildcard.setName("*");
        user.getRoles().iterator().next().setPermissions(new LinkedHashSet<>(List.of(wildcard)));
        user.setIsProfileCompleted(true);
        user.setRecoveryEmailVerified(true);
        user.setMustChangePassword(false);
        AuthSession session = new AuthSession();
        session.setUser(user);
        session.setSessionId("s-admin");
        session.setTenantId("erg");
        session.setPortal("admin");
        session.setExpiresAt(OffsetDateTime.now().plusHours(1));

        when(sessionRepository.findWithUserBySessionIdAndTenantId("s-admin", "erg"))
                .thenReturn(Optional.of(session));
        when(educationUnitRepository.findTop500ByOrderByNameAsc()).thenReturn(List.of());

        SessionBootstrapResponse response = service.currentBootstrap(
                "s-admin",
                "erg",
                new UserAccessContext("u-admin", "erg", List.of(), List.of(), null, null)
        );

        assertThat(response.portals()).containsExactly("*");
        assertThat(response.workspaces()).containsExactly("ADMIN", "AMS", "CRM", "STUDENT", "TEACHER");
        assertThat(response.tenantId()).isEqualTo("erg");
        assertThat(response.lifecycle().status()).isEqualTo("ACTIVE");
    }

    @Test
    void currentBootstrapProjectsGenericAdminToCanonicalAdminWorkspace() {
        SessionService service = new SessionService(
                sessionRepository,
                educationUnitRepository,
                classroomRepository,
                userPermissionOverrideRepository,
                userRoleAssignmentRepository
        );
        User user = userWithRole("u-local-admin", "admin", "admin.workspace.access");
        user.setIsProfileCompleted(true);
        user.setRecoveryEmailVerified(true);
        AuthSession session = new AuthSession();
        session.setUser(user);
        session.setSessionId("s-local-admin");
        session.setTenantId("erg");
        session.setPortal("admin");
        session.setExpiresAt(OffsetDateTime.now().plusHours(1));

        when(sessionRepository.findWithUserBySessionIdAndTenantId("s-local-admin", "erg"))
                .thenReturn(Optional.of(session));

        SessionBootstrapResponse response = service.currentBootstrap(
                "s-local-admin",
                "erg",
                new UserAccessContext("u-local-admin", "erg", List.of(), List.of(), null, null)
        );

        assertThat(response.portals()).containsExactly("lcms");
        assertThat(response.workspaces()).containsExactly("ADMIN");
    }

    @Test
    void currentBootstrapRejectsMoreThanFiveHundredManageableClasses() {
        SessionService service = new SessionService(
                sessionRepository, educationUnitRepository, classroomRepository, userPermissionOverrideRepository,
                userRoleAssignmentRepository);
        User user = userWithRole("u-admin", "system.super_admin");
        Permission wildcard = new Permission();
        wildcard.setName("*");
        user.getRoles().iterator().next().setPermissions(new LinkedHashSet<>(List.of(wildcard)));
        AuthSession session = new AuthSession();
        session.setUser(user);
        session.setSessionId("s-large");
        session.setTenantId("erg");
        session.setExpiresAt(OffsetDateTime.now().plusHours(1));
        EducationUnit school = educationUnit("school-1", "Large school", "school", null);
        List<Classroom> classes = IntStream.range(0, 501).mapToObj(index -> {
            Classroom classroom = new Classroom();
            classroom.setId("class-" + index);
            classroom.setSchoolId("school-1");
            classroom.setTenantId("erg");
            return classroom;
        }).toList();
        when(sessionRepository.findWithUserBySessionIdAndTenantId("s-large", "erg"))
                .thenReturn(Optional.of(session));
        when(educationUnitRepository.findTop500ByOrderByNameAsc()).thenReturn(List.of(school));
        when(classroomRepository.findByTenantIdAndSchoolIdInOrderByNameAsc(
                org.mockito.ArgumentMatchers.eq("erg"),
                org.mockito.ArgumentMatchers.eq(List.of("school-1")),
                any(Pageable.class)))
                .thenReturn(classes);

        SessionBootstrapResponse response = service.currentBootstrap(
                "s-large", "erg", new UserAccessContext("u-admin", "erg", List.of(), List.of(), null, null));

        assertThat(response.manageableClasses()).hasSize(500);
    }

    @Test
    void currentBootstrapForStudentSkipsUnitAndClassQueries() {
        SessionService service = newService();
        User user = assignedOnlyUser("u-stu");
        stubSession(user, "s-stu");
        when(userRoleAssignmentRepository.findActiveForUser(eq("u-stu"), eq("erg"), any(OffsetDateTime.class)))
                .thenReturn(List.of(assignment("u-stu", "lms.learner", "lms.quiz.play", "student.workspace.access")));

        SessionBootstrapResponse response = service.currentBootstrap("s-stu", "erg",
                new UserAccessContext("u-stu", "erg", List.of(), List.of(), null, null));

        assertThat(response.manageableUnits()).isEmpty();
        assertThat(response.manageableClasses()).isEmpty();
        verifyNoInteractions(educationUnitRepository, classroomRepository);
        verify(userRoleAssignmentRepository, times(1)).findActiveForUser(eq("u-stu"), eq("erg"), any(OffsetDateTime.class));
    }

    @Test
    void wildcardWithoutSystemSuperAdminRoleListsOnlyItsOwnTenant() {
        SessionService service = newService();
        User user = userWithRole("u-wild", "tenant_owner", "*");
        stubSession(user, "s-wild");
        when(educationUnitRepository.findByTenantIdOrderByNameAsc(eq("erg"), any(Pageable.class)))
                .thenReturn(List.of(educationUnit("school-1", "School", "school", null)));

        SessionBootstrapResponse response = service.currentBootstrap("s-wild", "erg",
                new UserAccessContext("u-wild", "erg", List.of(), List.of(), null, null));

        assertThat(response.manageableUnits()).extracting(unit -> unit.id()).containsExactly("school-1");
        verify(educationUnitRepository, never()).findTop500ByOrderByNameAsc();
    }

    @Test
    void currentIdentityRunsNoUnitOrClassQueries() {
        SessionService service = newService();
        User user = userWithRole("u-me", "teacher", "teacher.workspace.access");
        stubSession(user, "s-me");

        SessionIdentityResponse response = service.currentIdentity("s-me", "erg");

        assertThat(response.user().id()).isEqualTo("u-me");
        assertThat(response.tenantId()).isEqualTo("erg");
        assertThat(response.workspaces()).containsExactly("TEACHER");
        verifyNoInteractions(educationUnitRepository, classroomRepository);
    }

    @Test
    void currentIdentityTakesGrantsFromTheCallersPrincipalButStillReadsLifecycleFromTheUserRow() {
        SessionService service = newService();
        User user = userWithRole("u-me", "teacher", "teacher.workspace.access");
        user.setMustChangePassword(true);
        stubSession(user, "s-me");
        var principal = com.erg.ergspringboot.platform.security.ErgPrincipal.authenticated("u-me", "s-me", "erg",
                List.of("teacher"), List.of("teacher.workspace.access"), List.of(), List.of("lms"), "erg", "user", null);

        SessionIdentityResponse response = service.currentIdentity("s-me", "erg", principal);

        assertThat(response.workspaces()).containsExactly("TEACHER");
        assertThat(response.permissions().roles()).containsExactly("teacher");
        assertThat(response.lifecycle().mustChangePassword()).isTrue();
        verifyNoInteractions(userRoleAssignmentRepository, userPermissionOverrideRepository);
    }

    @Test
    void currentIdentityIgnoresAPrincipalOfAnotherSession() {
        SessionService service = newService();
        User user = userWithRole("u-me", "teacher", "teacher.workspace.access");
        stubSession(user, "s-me");
        var other = com.erg.ergspringboot.platform.security.ErgPrincipal.authenticated("u-me", "s-other", "erg",
                List.of("admin"), List.of("*"), List.of(), List.of("*"), "erg", "admin", null);

        SessionIdentityResponse response = service.currentIdentity("s-me", "erg", other);

        assertThat(response.permissions().roles()).containsExactly("teacher");
        verify(userRoleAssignmentRepository).findActiveForUser(eq("u-me"), eq("erg"), any());
    }

    @Test
    void currentScopePagesUnitsInSqlAndRejectsAUnitTheCallerCannotManage() {
        SessionService service = newService();
        User user = userWithRole("u-dir", "director");
        stubSession(user, "s-dir");
        when(educationUnitRepository.findDirectory(eq("erg"), eq("binh"), org.mockito.ArgumentMatchers.isNull(), any(Pageable.class)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(
                        List.of(educationUnit("school-1", "THCS Binh An", "school", null))));
        when(educationUnitRepository.findDirectory(eq("erg"), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), any(Pageable.class)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.<EducationUnit>of()));
        when(educationUnitRepository.findByIdAndTenantId("other-tenant-school", "erg")).thenReturn(Optional.empty());
        UserAccessContext access = new UserAccessContext("u-dir", "erg", List.of(), List.of(), null, null);

        SessionScopeResponse response = service.currentScope("s-dir", "erg", access,
                new SessionService.ScopeRequest("Binh", 0, 500, null, 100));

        assertThat(response.units().items()).extracting(unit -> unit.id()).containsExactly("school-1");
        assertThat(response.units().size()).isEqualTo(100);
        assertThat(response.classes().items()).isEmpty();
        assertThatThrownBy(() -> service.currentScope("s-dir", "erg", access,
                new SessionService.ScopeRequest(null, 0, 50, "other-tenant-school", 100)))
                .isInstanceOf(ForbiddenException.class);
    }

    private SessionService newService() {
        return new SessionService(sessionRepository, educationUnitRepository, classroomRepository,
                userPermissionOverrideRepository, userRoleAssignmentRepository);
    }

    private User userWithRole(String userId, String roleName, String... permissions) {
        Role role = new Role();
        role.setName(roleName);
        role.setPermissions(new LinkedHashSet<>(java.util.Arrays.stream(permissions).map(name -> {
            Permission permission = new Permission();
            permission.setName(name);
            return permission;
        }).toList()));
        User user = new User();
        user.setId(userId);
        user.setFullName("Teacher");
        user.setEmail("teacher@erg.edu.vn");
        user.setStatus("ACTIVE");
        user.setRoles(new LinkedHashSet<>(List.of(role)));
        return user;
    }

    @Test
    void currentBootstrapLoadsEducationUnitsFromScopedRoleAssignments() {
        SessionService service = new SessionService(
                sessionRepository,
                educationUnitRepository,
                classroomRepository,
                userPermissionOverrideRepository,
                userRoleAssignmentRepository
        );
        User user = userWithRole("u-teacher-2", "role_lms_subject_teacher");
        AuthSession session = new AuthSession();
        session.setUser(user);
        session.setSessionId("s2");
        session.setTenantId("erg");
        session.setExpiresAt(OffsetDateTime.now().plusHours(1));

        UserRoleAssignment assignment = new UserRoleAssignment();
        assignment.setUserId("u-teacher-2");
        assignment.setRoleId("role_lms_subject_teacher");
        assignment.setScopeType("SCHOOL");
        assignment.setScopeId("school-assigned-1");

        EducationUnit school = educationUnit("school-assigned-1", "THCS Truong Cong Dinh", "SECONDARY", null);

        when(sessionRepository.findWithUserBySessionIdAndTenantId("s2", "erg")).thenReturn(Optional.of(session));
        when(userRoleAssignmentRepository.findActiveForUser(eq("u-teacher-2"), eq("erg"), any(OffsetDateTime.class)))
                .thenReturn(List.of(assignment));
        when(educationUnitRepository.findByIdInOrderByNameAsc(any(Collection.class))).thenReturn(List.of(school));

        SessionBootstrapResponse response = service.currentBootstrap(
                "s2",
                "erg",
                new UserAccessContext("u-teacher-2", "erg", List.of(), List.of(), null, null)
        );

        assertThat(response.manageableUnits()).hasSize(1);
        assertThat(response.manageableUnits().getFirst().id()).isEqualTo("school-assigned-1");
        assertThat(response.manageableUnits().getFirst().type()).isEqualTo("school");
        assertThat(response.currentScope().level()).isEqualTo("school");
        assertThat(response.currentScope().unitId()).isEqualTo("school-assigned-1");
    }

    @Test
    void onlyRolesHoldingClassManageExpandToDescendantUnits() {
        SessionService service = new SessionService(sessionRepository, educationUnitRepository, classroomRepository,
                userPermissionOverrideRepository, userRoleAssignmentRepository);
        // Expansion follows the lms.class.manage permission now, not the role name.
        for (String roleName : List.of("vice_principal", "principal")) {
            User user = userWithRole("u-" + roleName, "staff");
            AuthSession session = new AuthSession();
            session.setUser(user);
            session.setSessionId("s-" + roleName);
            session.setTenantId("erg");
            session.setExpiresAt(OffsetDateTime.now().plusHours(1));
            Role role = new Role();
            role.setName(roleName);
            if ("principal".equals(roleName)) {
                Permission classManage = new Permission();
                classManage.setName("lms.class.manage");
                role.setPermissions(new LinkedHashSet<>(List.of(classManage)));
            }
            UserRoleAssignment assignment = new UserRoleAssignment();
            assignment.setUserId(user.getId());
            assignment.setRoleId("role-" + roleName);
            assignment.setRole(role);
            assignment.setScopeType("school");
            assignment.setScopeId("school-1");
            when(sessionRepository.findWithUserBySessionIdAndTenantId("s-" + roleName, "erg"))
                    .thenReturn(Optional.of(session));
            when(userRoleAssignmentRepository.findActiveForUser(eq(user.getId()), eq("erg"), any(OffsetDateTime.class)))
                    .thenReturn(List.of(assignment));
            when(educationUnitRepository.findByIdInOrderByNameAsc(any(Collection.class)))
                    .thenReturn(List.of(educationUnit("school-1", "School", "school", null)));
            org.mockito.Mockito.lenient().when(educationUnitRepository.findByTenantIdAndParentIdInOrderByNameAsc(
                            eq("erg"), any(Collection.class), any(Pageable.class)))
                    .thenAnswer(invocation -> ((Collection<?>) invocation.getArgument(1)).contains("school-1")
                            ? List.of(educationUnit("campus-1", "Campus", "campus", "school-1")) : List.of());

            SessionBootstrapResponse response = service.currentBootstrap("s-" + roleName, "erg",
                    new UserAccessContext(user.getId(), "erg", List.of(), List.of(), null, null));

            assertThat(response.manageableUnits()).as(roleName).extracting(unit -> unit.id())
                    .containsExactlyInAnyOrderElementsOf("principal".equals(roleName)
                            ? List.of("school-1", "campus-1") : List.of("school-1"));
        }
    }

    @Test
    void currentBootstrapResolvesStudentFromRoleAssignmentsAndNeverHoldsItInTheLifecycle() {
        SessionService service = new SessionService(sessionRepository, educationUnitRepository, classroomRepository,
                userPermissionOverrideRepository, userRoleAssignmentRepository);
        User user = assignedOnlyUser("u-student");
        user.setMustChangePassword(true);
        user.setIsProfileCompleted(false);
        user.setRecoveryEmailVerified(false);
        stubSession(user, "s-student");
        when(userRoleAssignmentRepository.findActiveForUser(eq("u-student"), eq("erg"), any(OffsetDateTime.class)))
                .thenReturn(List.of(assignment("u-student", "lms.learner", "lms.quiz.play", "lms.assignment.submit", "student.workspace.access")));

        SessionBootstrapResponse response = service.currentBootstrap("s-student", "erg",
                new UserAccessContext("u-student", "erg", List.of(), List.of(), null, null));

        assertThat(response.workspaces()).containsExactly("STUDENT");
        assertThat(response.permissions().roles()).contains("lms.learner");
        assertThat(response.permissions().grantedPermissions()).contains("lms.quiz.play", "lms.assignment.submit");
        assertThat(response.lifecycle().status()).isEqualTo("ACTIVE");
        assertThat(response.lifecycle().nextSteps()).isEmpty();
    }

    @Test
    void currentBootstrapResolvesTeacherWorkspaceFromRoleAssignments() {
        SessionService service = new SessionService(sessionRepository, educationUnitRepository, classroomRepository,
                userPermissionOverrideRepository, userRoleAssignmentRepository);
        User user = assignedOnlyUser("u-assigned-teacher");
        user.setMustChangePassword(true);
        stubSession(user, "s-assigned-teacher");
        when(userRoleAssignmentRepository.findActiveForUser(eq("u-assigned-teacher"), eq("erg"), any(OffsetDateTime.class)))
                .thenReturn(List.of(assignment("u-assigned-teacher", "teacher", "lms.classes.read", "teacher.workspace.access")));

        SessionBootstrapResponse response = service.currentBootstrap("s-assigned-teacher", "erg",
                new UserAccessContext("u-assigned-teacher", "erg", List.of(), List.of(), null, null));

        assertThat(response.workspaces()).contains("TEACHER");
        assertThat(response.lifecycle().status()).isEqualTo("FIRST_LOGIN_RESTRICTED");
        assertThat(response.lifecycle().nextSteps()).contains("CHANGE_PASSWORD");
    }

    @Test
    void currentSessionResolvesRolesFromRoleAssignmentsLikeTheBootstrap() {
        SessionService service = new SessionService(sessionRepository, educationUnitRepository, classroomRepository,
                userPermissionOverrideRepository, userRoleAssignmentRepository);
        User user = assignedOnlyUser("u-student-ctx");
        AuthSession session = new AuthSession();
        session.setUser(user);
        session.setSessionId("s-student-ctx");
        session.setTenantId("erg");
        session.setExpiresAt(OffsetDateTime.now().plusHours(1));
        when(sessionRepository.findBySessionIdAndTenantId("s-student-ctx", "erg")).thenReturn(Optional.of(session));
        when(userRoleAssignmentRepository.findActiveForUser(eq("u-student-ctx"), eq("erg"), any(OffsetDateTime.class)))
                .thenReturn(List.of(assignment("u-student-ctx", "lms.learner", "lms.quiz.play")));

        assertThat(service.currentSession("s-student-ctx", "erg").roles()).contains("lms.learner");
    }

    private User assignedOnlyUser(String userId) {
        User user = new User();
        user.setId(userId);
        user.setTenantId("erg");
        user.setFullName("Assigned");
        user.setStatus("ACTIVE");
        user.setRoles(new LinkedHashSet<>());
        return user;
    }

    private void stubSession(User user, String sessionId) {
        AuthSession session = new AuthSession();
        session.setUser(user);
        session.setSessionId(sessionId);
        session.setTenantId("erg");
        session.setExpiresAt(OffsetDateTime.now().plusHours(1));
        when(sessionRepository.findWithUserBySessionIdAndTenantId(sessionId, "erg")).thenReturn(Optional.of(session));
    }

    private UserRoleAssignment assignment(String userId, String roleName, String... permissions) {
        Role role = new Role();
        role.setName(roleName);
        role.setPermissions(new LinkedHashSet<>(java.util.Arrays.stream(permissions).map(name -> {
            Permission permission = new Permission();
            permission.setName(name);
            return permission;
        }).toList()));
        UserRoleAssignment assignment = new UserRoleAssignment();
        assignment.setUserId(userId);
        assignment.setRoleId("role-" + roleName);
        assignment.setRole(role);
        return assignment;
    }

    private EducationUnit educationUnit(String id, String name, String type, String parentId) {
        EducationUnit educationUnit = new EducationUnit();
        educationUnit.setId(id);
        educationUnit.setName(name);
        educationUnit.setType(type);
        educationUnit.setParentId(parentId);
        return educationUnit;
    }
}
