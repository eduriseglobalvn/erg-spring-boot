package com.erg.ergspringboot.users.internal.create;

import com.erg.ergspringboot.common.request.users.UserRequests.AdminCreateUserRequest;
import com.erg.ergspringboot.common.response.users.UserResponses.AccountLifecycleResponse;
import com.erg.ergspringboot.common.response.users.UserResponses.CredentialDeliveryResponse;
import com.erg.ergspringboot.common.response.users.UserResponses.ProvisionedUserResponse;
import com.erg.ergspringboot.common.response.users.UserResponses.UserCreatedResponse;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.users.persistence.auth.AuthLoginAttemptRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.authorization.Role;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScope;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserActivity;
import com.erg.ergspringboot.platform.security.ErgAuthProperties;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.ProtectedRolePolicy;
import com.erg.ergspringboot.platform.security.EffectiveGrants;
import com.erg.ergspringboot.platform.security.ExternalAccounts;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.authorization.RoleRepository;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScopeRepository;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.AccountMailSender;
import com.erg.ergspringboot.users.CredentialHasher;
import com.erg.ergspringboot.users.UserAuditContext;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Owns account provisioning, invitation and temporary credential rotation. */
@Service
public class UserProvisioningUseCase {
    private static final String DEFAULT_TENANT = "erg";
    private final UserRepository users; private final AuthSessionRepository sessions;
    private final RoleRepository roles; private final UserAccessScopeRepository scopes;
    private final UserActivityRepository activities; private final CredentialHasher passwords;
    private final AccountMailSender mail; private final ProtectedRolePolicy rolePolicy = new ProtectedRolePolicy();
    private EffectiveGrants grants;
    private final AuthLoginAttemptRepository loginAttempts;
    private final ErgAuthProperties authProperties;

    public UserProvisioningUseCase(UserRepository users, AuthSessionRepository sessions, RoleRepository roles,
            UserAccessScopeRepository scopes, UserActivityRepository activities,
            CredentialHasher passwords, AccountMailSender mail, UserRoleAssignmentRepository assignments,
            AuthLoginAttemptRepository loginAttempts,
            ErgAuthProperties authProperties) {
        this.loginAttempts = loginAttempts; this.authProperties = authProperties;
        this.users = users; this.sessions = sessions; this.roles = roles; this.scopes = scopes;
        this.activities = activities; this.passwords = passwords; this.mail = mail; this.grants = new EffectiveGrants(assignments);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEffectiveGrants(EffectiveGrants grants) {
        this.grants = grants;
    }

    private com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository units;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEducationUnits(com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository units) {
        this.units = units;
    }

    @Transactional
    public UserCreatedResponse create(AdminCreateUserRequest request, UserAuditContext audit, ErgPrincipal actor) {
        String email = request.primaryEmail().trim().toLowerCase();
        String recovery = optionalEmail(request.recoveryEmail());
        if (email.equals(recovery)) throw new BadRequestException("recovery email must differ from primary email");
        String delivery = delivery(request.credentialDelivery());
        if (users.existsByUsernameIgnoreCase(email)) throw new ConflictException("username already registered");
        if (users.existsByEmailIgnoreCase(email)) throw new ConflictException("email already registered");
        String credential = IdGenerator.newId() + "Aa1!";
        List<String> requestedRoles = request.roleGroupIds().stream().map(String::trim)
                .filter(value -> !value.isBlank()).distinct().toList();
        List<Role> assignedRoles = roles.findByNameInIgnoreCase(requestedRoles);
        if (assignedRoles.size() != requestedRoles.size())
            throw new BadRequestException("one or more role groups were not found");
        rolePolicy.assertCanGrant(actor, assignedRoles);
        com.erg.ergspringboot.platform.security.AccountActionGuard.assertNotConsoleOnly(
                assignedRoles.stream().map(Role::getId).toList());
        com.erg.ergspringboot.platform.security.AccountActionGuard.assertRoleCombination(
                assignedRoles.stream().map(Role::getId).toList());
        Set<String> requestedSet = new LinkedHashSet<>(requestedRoles);
        if (request.policies().stream().anyMatch(policy -> !requestedSet.contains(policy.roleGroup())))
            throw new BadRequestException("policy role group must be assigned to the user");
        User user = new User(); user.setId(IdGenerator.newId()); user.setUsername(email); user.setEmail(email);
        user.setPasswordHash(passwords.hash(credential)); user.setFullName(trim(request.fullName()));
        user.setPhone(trim(request.phone())); user.setRecoveryEmail(recovery); user.setRecoveryEmailVerified(false);
        user.setMustChangePassword(true); user.setStatus("ACTIVE"); user.setProvider("local");
        user.setAccountType(request.external() ? ExternalAccounts.EXTERNAL : "erg"); user.setTenantId(actor == null ? DEFAULT_TENANT : tenant(actor.tenantId()));
        user.setIsProfileCompleted(!blank(user.getFullName()) && !blank(user.getPhone()));
        user.setLoginCount(0L); user.setRoles(new LinkedHashSet<>(assignedRoles)); users.save(user);
        List<UserAccessScope> namedScopes = request.policies().stream().map(policy -> {
            UserAccessScope scope = new UserAccessScope(); scope.setId(IdGenerator.newId()); scope.setUserId(user.getId());
            scope.setEducationUnitId(policy.scopeId().trim()); scope.setRole(policy.roleGroup().trim());
            scope.setModules(policy.modules().stream().map(String::trim).filter(v -> !v.isBlank()).distinct()
                    .collect(Collectors.joining(","))); return scope;
        }).toList();
        List<UserAccessScope> savedScopes = withCreatorsUnits(actor, user, assignedRoles, requestedRoles, namedScopes);
        scopes.saveAll(savedScopes);
        mail.sendTeacherInvite(email, user.getFullName(), credential);
        record(user, audit, "TEACHER_ACCOUNT_PROVISIONED", "Teacher account provisioned", Map.of(),
                Map.of("status", user.getStatus(), "credentialDelivery", delivery,
                        "roleGroups", requestedRoles, "scopeCount", savedScopes.size()));
        return new UserCreatedResponse(new ProvisionedUserResponse(user.getId(), email, user.getFullName(), user.getStatus()),
                lifecycle(user), "EMAIL_INVITE".equals(delivery) ? "QUEUED_FOR_DELIVERY" : "READY",
                "ONE_TIME_PASSWORD".equals(delivery) ? credential : null);
    }

    /**
     * Someone who runs only some units (a centre manager) creates teachers and students for those units alone: units named
     * in the request must be theirs, and with none named the account is tied to all of theirs.
     */
    private List<UserAccessScope> withCreatorsUnits(ErgPrincipal actor, User user, List<Role> assignedRoles,
            List<String> requestedRoles, List<UserAccessScope> named) {
        if (actor == null || assignedRoles.stream().noneMatch(role ->
                com.erg.ergspringboot.platform.security.AccountActionGuard.givesFrontLine(actor, role.getId()))) return named;
        List<String> units = com.erg.ergspringboot.platform.security.AccountActionGuard.unitsForNewFrontLineAccount(actor);
        if (units.isEmpty()) return named;
        if (named.stream().anyMatch(scope -> !units.contains(scope.getEducationUnitId()))) {
            throw new com.erg.ergspringboot.exception.ForbiddenException(
                    com.erg.ergspringboot.platform.security.AccountActionGuard.DENIED_MESSAGE);
        }
        if (!named.isEmpty()) return named;
        // The schools, not the centre above them: a teacher's own unit is a school.
        List<String> schools = this.units == null ? units : this.units
                .findByTenantIdAndIdInOrderByNameAsc(user.getTenantId(), units, org.springframework.data.domain.Pageable.unpaged())
                .stream().filter(unit -> "school".equalsIgnoreCase(unit.getType())).map(unit -> unit.getId()).toList();
        return (schools.isEmpty() ? units : schools).stream().map(unit -> {
            UserAccessScope scope = new UserAccessScope(); scope.setId(IdGenerator.newId()); scope.setUserId(user.getId());
            scope.setEducationUnitId(unit); scope.setRole(requestedRoles.get(0)); scope.setModules(""); return scope;
        }).toList();
    }

    @Transactional
    public CredentialDeliveryResponse reset(String userId, String tenantId, String requestedDelivery,
            UserAuditContext audit) {
        User user = users.findByIdAndTenantId(userId, tenant(tenantId))
                .orElseThrow(() -> new ResourceNotFoundException("user not found"));
        String delivery = delivery(requestedDelivery);
        boolean previous = Boolean.TRUE.equals(user.getMustChangePassword());
        String credential = IdGenerator.newId() + "Aa1!";
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        // STU-01: a student account is never forced to change its password.
        boolean forceChange = !grants.isStudentOnly(user, now);
        user.setPasswordHash(passwords.hash(credential)); if (forceChange) user.setMustChangePassword(true); users.save(user);
        List<AuthSession> active = sessions.findByUserIdAndTenantIdAndRevokedAtIsNull(userId, tenant(tenantId));
        active.forEach(session -> { session.setRevokedAt(now); session.setRevokedReason("credential_reset"); });
        if (!active.isEmpty()) sessions.saveAll(active);
        loginAttempts.recordCredentialReset(user.getTenantId(), user.getId(), now);
        mail.sendCredentialReset(user.getEmail(), user.getFullName(), credential);
        record(user, audit, "EMAIL_INVITE".equals(delivery) ? "TEACHER_INVITE_RESENT" : "TEACHER_CREDENTIAL_RESET",
                "Teacher temporary credential rotated", Map.of("mustChangePassword", previous),
                Map.of("mustChangePassword", Boolean.TRUE.equals(user.getMustChangePassword()), "credentialDelivery", delivery, "revokedSessions", active.size()));
        return new CredentialDeliveryResponse("EMAIL_INVITE".equals(delivery) ? "QUEUED_FOR_DELIVERY" : "READY",
                "ONE_TIME_PASSWORD".equals(delivery) ? credential : null);
    }

    /** End of the temporary lockout after repeated wrong passwords; empty when the login is not locked. */
    @Transactional(readOnly = true)
    public Optional<OffsetDateTime> loginLockedUntil(String userId) {
        return AuthLoginAttemptRepository.lockedUntil(
                loginAttempts.findSignalsByUserId(userId, PageRequest.of(0, AuthLoginAttemptRepository.LOCKOUT_SCAN_LIMIT)),
                authProperties.getMaxFailedLogin(), authProperties.getFailedLoginWindow(), authProperties.getBlockDuration(),
                OffsetDateTime.now(ZoneOffset.UTC));
    }

    /** Lifts the temporary lockout; password, status and sessions stay as they are. Does nothing when not locked. */
    @Transactional
    public void unlockLogin(String userId, String tenantId, UserAuditContext audit) {
        User user = users.findByIdAndTenantId(userId, tenant(tenantId))
                .orElseThrow(() -> new ResourceNotFoundException("user not found"));
        loginLockedUntil(userId).ifPresent(until -> {
            loginAttempts.recordCredentialReset(user.getTenantId(), userId, OffsetDateTime.now(ZoneOffset.UTC));
            record(user, audit, "EMPLOYEE_LOGIN_UNLOCKED", "Employee login lockout lifted",
                    Map.of("lockedUntil", until.toString()), Map.of("locked", false));
        });
    }

    private void record(User target, UserAuditContext audit, String action, String description,
            Map<String,Object> before, Map<String,Object> after) {
        UserAuditContext context = audit == null ? new UserAuditContext(target.getId(), null, null, null) : audit;
        UserActivity a = new UserActivity(); a.setId(IdGenerator.newId());
        a.setUserId(blank(context.actorUserId()) ? target.getId() : context.actorUserId());
        a.setTenantId(tenant(target.getTenantId())); a.setAction(action); a.setTargetUserId(target.getId());
        a.setIpAddress(trim(context.ipAddress())); a.setUserAgent(trim(context.userAgent()));
        a.setDescription(description); a.setRequestId(trim(context.requestId()));
        a.setMetadata(Map.of("before",before,"after",after)); a.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        activities.save(a);
    }
    private AccountLifecycleResponse lifecycle(User user) { List<String> next = new ArrayList<>();
        next.addAll(user.firstLoginSteps());
        String status = next.isEmpty()?"ACTIVE":("INVITED".equalsIgnoreCase(user.getStatus())?"PROVISIONED":"FIRST_LOGIN_RESTRICTED");
        String e=user.getRecoveryEmail(); String masked=e==null||!e.contains("@")?null:e.substring(0,1)+"***"+e.substring(e.indexOf('@'));
        return new AccountLifecycleResponse(status,Boolean.TRUE.equals(user.getIsProfileCompleted()),masked,
                Boolean.TRUE.equals(user.getRecoveryEmailVerified()),Boolean.TRUE.equals(user.getMustChangePassword()),List.copyOf(next)); }
    private String delivery(String v) { String d=v==null?"":v.trim().toUpperCase();
        if(!List.of("EMAIL_INVITE","ONE_TIME_PASSWORD").contains(d)) throw new BadRequestException("invalid credential delivery"); return d; }
    private String optionalEmail(String v){String n=trim(v);return n==null?null:n.toLowerCase();}
    private String tenant(String v){return blank(v)?DEFAULT_TENANT:v.trim();}
    private String trim(String v){return blank(v)?null:v.trim();}
    private boolean blank(String v){return v==null||v.isBlank();}
}
