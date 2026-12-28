package com.erg.ergspringboot.users.internal.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.dto.users.EmployeeDtos.EmployeeProfileRequest;
import com.erg.ergspringboot.common.dto.users.EmployeeDtos.UpdateEmployeeRequest;
import com.erg.ergspringboot.common.response.users.UserResponses.UserDetailResponse;
import com.erg.ergspringboot.common.response.users.UserResponses.UserItemResponse;
import com.erg.ergspringboot.common.response.users.UserResponses.UserListResponse;
import com.erg.ergspringboot.common.response.users.UserResponses.Meta;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.SecurityEvent;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import com.erg.ergspringboot.users.persistence.EmployeeProfile;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.EmployeeProfileRepository;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.auth.SecurityEventRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.users.ScopedRoleAssigner;
import com.erg.ergspringboot.users.UserAuditContext;
import com.erg.ergspringboot.users.UserOperations;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EmployeeManagementServiceTest {

    @Mock private UserOperations userOperations;
    @Mock private EmployeeProfileRepository profileRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserActivityRepository activityRepository;
    @Mock private AuthSessionRepository sessionRepository;
    @Mock private SecurityEventRepository securityEventRepository;
    @Mock private UserRoleAssignmentRepository roleAssignmentRepository;
    @Mock private ScopedRoleAssigner scopedRoleAssignmentService;
    @Mock private com.erg.ergspringboot.platform.security.AccountActionGuard guard;
    private EmployeeManagementService service;

    @BeforeEach
    void setUp() {
        service = new EmployeeManagementService(
                userOperations,
                profileRepository,
                userRepository,
                activityRepository,
                sessionRepository,
                securityEventRepository,
                roleAssignmentRepository,
                scopedRoleAssignmentService,
                guard);
    }

    @Test
    void detailUsesTenantQualifiedAccountAndProfessionalProfile() {
        UserDetailResponse account = mock(UserDetailResponse.class);
        EmployeeProfile profile = profile("profile-1", "tenant-a", "user-1", "GV-001");
        when(userOperations.getUserDetail("user-1", "tenant-a")).thenReturn(account);
        when(profileRepository.findByUserIdAndTenantId("user-1", "tenant-a")).thenReturn(Optional.of(profile));

        var lockedUntil = java.time.OffsetDateTime.parse("2026-12-23T03:15:00Z");
        when(userOperations.loginLockedUntil("user-1")).thenReturn(Optional.of(lockedUntil));

        var response = service.getEmployee("user-1", "tenant-a");

        assertThat(response.loginLockedUntil()).isEqualTo(lockedUntil);

        assertThat(response.account()).isSameAs(account);
        assertThat(response.profile().employeeCode()).isEqualTo("GV-001");
        verify(profileRepository).findByUserIdAndTenantId("user-1", "tenant-a");
    }

    @Test
    void updatePersistsEditableBasicAndProfessionalFieldsWithAudit() {
        User user = new User();
        user.setId("user-1");
        user.setTenantId("tenant-a");
        user.setFullName("Old Name");
        EmployeeProfile profile = profile("profile-1", "tenant-a", "user-1", "GV-001");
        when(userRepository.findByIdAndTenantId("user-1", "tenant-a")).thenReturn(Optional.of(user));
        when(profileRepository.findByUserIdAndTenantId("user-1", "tenant-a")).thenReturn(Optional.of(profile));
        when(profileRepository.existsByTenantIdAndEmployeeCodeIgnoreCaseAndUserIdNot("tenant-a", "GV-002", "user-1"))
                .thenReturn(false);
        when(userOperations.getUserDetail("user-1", "tenant-a")).thenReturn(mock(UserDetailResponse.class));
        UpdateEmployeeRequest request = new UpdateEmployeeRequest(
                "Teacher Two",
                "0909000000",
                new EmployeeProfileRequest(
                        "GV-002", "training", "Senior Teacher", "FULL_TIME",
                        LocalDate.parse("2024-01-01"), null, new BigDecimal("7.5"),
                        "Seven years teaching", "manager-1", "HCM", Map.of("phone", "0911000000"), null
                )
        );

        var response = service.updateEmployee(
                "user-1",
                "tenant-a",
                request,
                new UserAuditContext("admin-1", "request-1", "127.0.0.1", "JUnit")
        );

        assertThat(user.getFullName()).isEqualTo("Teacher Two");
        assertThat(user.getPhone()).isEqualTo("0909000000");
        assertThat(profile.getEmployeeCode()).isEqualTo("GV-002");
        assertThat(response.profile().experienceYears()).isEqualByComparingTo("7.5");
        verify(userRepository).save(user);
        verify(profileRepository).save(profile);
        verify(activityRepository).save(ArgumentCaptor.forClass(com.erg.ergspringboot.users.persistence.UserActivity.class).capture());
    }

    @Test
    void listEnrichesProfileScopeActiveDevicesAndLatestRiskWithoutChangingPagination() {
        UserItemResponse user = new UserItemResponse(
                "user-1", "teacher@erg.edu.vn", "Teacher One", null, "0909", "ACTIVE",
                "internal", "employee", "password", List.of("lms_teacher"), true,
                "2026-07-15T08:00:00Z", "2024-01-01T00:00:00Z");
        when(userOperations.listUsers("tenant-a", 1, 25, null, null, null))
                .thenReturn(new UserListResponse(List.of(user), new Meta(1, 25, 1, 1)));
        EmployeeProfile profile = profile("profile-1", "tenant-a", "user-1", "GV-001");
        profile.setDepartmentId("training"); profile.setJobTitle("Senior Teacher");
        when(profileRepository.findByTenantIdAndUserIdIn("tenant-a", List.of("user-1")))
                .thenReturn(List.of(profile));
        AuthSession desktop = new AuthSession(); desktop.setUserId("user-1"); desktop.setPlatform("WEB_DESKTOP");
        AuthSession mobile = new AuthSession(); mobile.setUserId("user-1"); mobile.setPlatform("WEB_MOBILE");
        when(sessionRepository.findByUserIdInAndTenantIdAndRevokedAtIsNull(List.of("user-1"), "tenant-a"))
                .thenReturn(List.of(desktop, mobile));
        UserRoleAssignment assignment = new UserRoleAssignment(); assignment.setUserId("user-1");
        assignment.setScopeType("SCHOOL"); assignment.setScopeId("school-1");
        when(roleAssignmentRepository.findActiveForUsers(
                org.mockito.ArgumentMatchers.eq("tenant-a"),
                org.mockito.ArgumentMatchers.eq(List.of("user-1")),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(assignment));
        SecurityEventRepository.LatestRisk risk = new SecurityEventRepository.LatestRisk() {
            public String getUserId() { return "user-1"; }
            public String getRiskCode() { return "RAPID_SESSION_REPLACEMENT"; }
            public String getSeverity() { return "HIGH"; }
        };
        when(securityEventRepository.findLatestRiskByUserIds("tenant-a", List.of("user-1"))).thenReturn(List.of(risk));

        var response = service.listEmployees("tenant-a", 1, 25, null, null, null);

        assertThat(response.meta().total()).isEqualTo(1);
        assertThat(response.users()).singleElement().satisfies(employee -> {
            assertThat(employee.employeeCode()).isEqualTo("GV-001");
            assertThat(employee.teacherType()).isEqualTo("REGULAR");
            assertThat(employee.scopes()).containsExactly("SCHOOL:school-1");
            assertThat(employee.activeDeviceCount()).isEqualTo(2);
            assertThat(employee.activePlatforms()).containsExactly("WEB_DESKTOP", "WEB_MOBILE");
            assertThat(employee.riskCode()).isEqualTo("RAPID_SESSION_REPLACEMENT");
        });
    }

    @Test
    void teacherTypeIsStoredKeptOnNullAndRegularForANewProfile() {
        User user = new User();
        user.setId("user-1");
        user.setTenantId("tenant-a");
        EmployeeProfile existing = profile("profile-1", "tenant-a", "user-1", "GV-001");
        when(userRepository.findByIdAndTenantId("user-1", "tenant-a")).thenReturn(Optional.of(user));
        when(profileRepository.findByUserIdAndTenantId("user-1", "tenant-a")).thenReturn(Optional.of(existing));
        when(profileRepository.save(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> call.getArgument(0));
        when(userOperations.getUserDetail("user-1", "tenant-a")).thenReturn(mock(UserDetailResponse.class));

        assertThat(update("VISITING").profile().teacherType()).isEqualTo("VISITING");
        assertThat(update(null).profile().teacherType()).isEqualTo("VISITING");

        when(profileRepository.findByUserIdAndTenantId("user-1", "tenant-a")).thenReturn(Optional.empty());
        assertThat(update(null).profile().teacherType()).isEqualTo("REGULAR");
    }

    @Test
    void datesAndEmergencyContactAreKeptWhenTheRequestLeavesThemOut() {
        User user = new User();
        user.setId("user-1");
        user.setTenantId("tenant-a");
        EmployeeProfile existing = profile("profile-1", "tenant-a", "user-1", "GV-001");
        existing.setJoinedAt(LocalDate.parse("2024-09-01"));
        existing.setTerminatedAt(LocalDate.parse("2026-05-31"));
        existing.setEmergencyContact(Map.of("phone", "0911000000"));
        existing.setJobTitle("Teacher");
        when(userRepository.findByIdAndTenantId("user-1", "tenant-a")).thenReturn(Optional.of(user));
        when(profileRepository.findByUserIdAndTenantId("user-1", "tenant-a")).thenReturn(Optional.of(existing));
        when(profileRepository.save(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> call.getArgument(0));
        when(userOperations.getUserDetail("user-1", "tenant-a")).thenReturn(mock(UserDetailResponse.class));

        var saved = update(null).profile();

        assertThat(saved.joinedAt()).isEqualTo("2024-09-01");
        assertThat(saved.terminatedAt()).isEqualTo("2026-05-31");
        assertThat(saved.emergencyContact()).isEqualTo(Map.of("phone", "0911000000"));
        // The web form clears the other fields by leaving them out.
        assertThat(saved.jobTitle()).isNull();
    }

    @Test
    void anUnknownTeacherTypeFailsValidation() {
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertThat(validator.validate(typed("PART_TIME"))).extracting(v -> v.getPropertyPath().toString())
                    .containsExactly("teacherType");
            assertThat(validator.validate(typed("REGULAR"))).isEmpty();
            assertThat(validator.validate(typed(null))).isEmpty();
        }
    }

    @Test
    void aPersonWithoutAProfileIsListedAsRegular() {
        UserItemResponse user = new UserItemResponse(
                "user-2", "new@erg.edu.vn", "No Profile", null, null, "ACTIVE",
                "internal", "employee", "password", List.of(), true, null, "2024-01-01T00:00:00Z");
        when(userOperations.listUsers("tenant-a", 1, 25, null, null, null))
                .thenReturn(new UserListResponse(List.of(user), new Meta(1, 25, 1, 1)));

        assertThat(service.listEmployees("tenant-a", 1, 25, null, null, null).users())
                .singleElement().extracting(e -> e.teacherType()).isEqualTo("REGULAR");
    }

    private com.erg.ergspringboot.common.dto.users.EmployeeDtos.EmployeeDetailResponse update(String teacherType) {
        return service.updateEmployee("user-1", "tenant-a", new UpdateEmployeeRequest(null, null, typed(teacherType)),
                new UserAuditContext("admin-1", "request-1", "127.0.0.1", "JUnit"));
    }

    private static EmployeeProfileRequest typed(String teacherType) {
        return new EmployeeProfileRequest("GV-001", null, null, null, null, null, null, null, null, null, null, teacherType);
    }

    private EmployeeProfile profile(String id, String tenantId, String userId, String employeeCode) {
        EmployeeProfile profile = new EmployeeProfile();
        profile.setId(id);
        profile.setTenantId(tenantId);
        profile.setUserId(userId);
        profile.setEmployeeCode(employeeCode);
        return profile;
    }
}
