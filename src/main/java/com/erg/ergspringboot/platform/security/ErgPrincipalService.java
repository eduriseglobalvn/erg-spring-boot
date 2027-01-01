package com.erg.ergspringboot.platform.security;

import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.authorization.Permission;
import com.erg.ergspringboot.users.persistence.authorization.UserPermissionOverride;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.auth.AuthTokenService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ErgPrincipalService {

    private final AuthSessionRepository sessionRepository;
    private final AuthTokenService tokenService;
    private final AuthSessionTenantResolver tenantResolver;
    private UserRoleAssignmentRepository userRoleAssignmentRepository;
    private EffectiveGrants effectiveGrants;
    private PrincipalCache principalCache;
    // Token hashes with a definite "no active session" answer; stops a retrying client from re-running the DB path.
    private final Cache<String, Boolean> unknownTokens = Caffeine.newBuilder()
            .maximumSize(50_000).expireAfterWrite(Duration.ofSeconds(5)).build();
    // A session's tenant never changes; the cached value only skips the resolve transaction, loadPrincipal still validates the session.
    private final Cache<String, String> tokenTenants = Caffeine.newBuilder()
            .maximumSize(50_000).expireAfterWrite(Duration.ofMinutes(10)).build();
    private TeacherClassScopeProvider teacherClassScopes;

    @Autowired
    public ErgPrincipalService(
            AuthSessionRepository sessionRepository,
            AuthTokenService tokenService,
            AuthSessionTenantResolver tenantResolver
    ) {
        this.sessionRepository = sessionRepository;
        this.tokenService = tokenService;
        this.tenantResolver = tenantResolver;
    }

    /** Compatibility constructor for focused unit tests and old embedders. */
    public ErgPrincipalService(
            AuthSessionRepository sessionRepository,
            AuthTokenService tokenService
    ) {
        this(sessionRepository, tokenService, null);
    }

    @Transactional(readOnly = true)
    public Optional<ErgPrincipal> fromBearerToken(String bearerToken, String tenantId) {
        if (bearerToken == null || bearerToken.isBlank()) {
            return Optional.empty();
        }
        String requestedTenantId = SecurityUtils.trimToNull(tenantId);
        if (requestedTenantId == null) {
            return fromBearerToken(bearerToken);
        }
        // Focused embedders/tests may construct this service without the JDBC
        // resolver. Keep that compatibility path fully in-memory and fail
        // closed on a tenant mismatch; production always uses the resolver
        // before entering the tenant-scoped repository query below.
        if (tenantResolver == null) {
            return uniqueSession(bearerToken, false)
                    .filter(session -> requestedTenantId.equals(session.getTenantId()))
                    .map(this::principal);
        }
        Optional<String> resolvedTenantId = resolveTenantId(bearerToken);
        if (!resolvedTenantId.filter(requestedTenantId::equals).isPresent()) {
            return Optional.empty();
        }
        return loadPrincipal(bearerToken, requestedTenantId);
    }

    /**
     * Loads the principal for a tenant the caller already resolved from this token through
     * {@link #resolveTenantId(String)}, so the session tenant lookup is not repeated. Never pass a
     * client-supplied tenant here; that goes through {@link #fromBearerToken(String, String)}.
     */
    @Transactional(readOnly = true)
    public Optional<ErgPrincipal> fromBearerTokenForResolvedTenant(String bearerToken, String resolvedTenantId) {
        if (tenantResolver == null || bearerToken == null || bearerToken.isBlank()) {
            return fromBearerToken(bearerToken, resolvedTenantId);
        }
        Optional<ErgPrincipal> principal = loadPrincipal(bearerToken, AuthenticatedTenant.require(resolvedTenantId));
        if (principal.isEmpty()) {
            // The tenant came from this token's own session, so an empty load is definite (a DB error throws instead).
            unknownTokens.put(tokenService.hashToken(bearerToken.trim()), Boolean.TRUE);
        }
        return principal;
    }

    /** A principal cached by an earlier successful load of this token; no database access. */
    public Optional<ErgPrincipal> cachedPrincipal(String bearerToken) {
        if (principalCache == null || bearerToken == null || bearerToken.isBlank()) {
            return Optional.empty();
        }
        return principalCache.get(tokenService.hashToken(bearerToken.trim()));
    }

    private Optional<ErgPrincipal> loadPrincipal(String bearerToken, String tenantId) {
        String tokenHash = tokenService.hashToken(bearerToken.trim());
        long epoch = principalCache == null ? 0 : principalCache.epoch();
        Optional<AuthSession> session = sessionRepository
                .findPrincipalByAccessTokenHashAndTenantId(tokenHash, tenantId)
                .filter(this::active);
        Instant validUntil = session.map(this::validUntil).orElse(null);
        if (session.isEmpty()) {
            // Not the current token: it may be the one the last refresh replaced, still inside its grace.
            session = sessionRepository.findPrincipalByPreviousAccessTokenHashAndTenantId(tokenHash, tenantId)
                    .filter(this::sessionUsable)
                    .filter(previous -> previous.getPreviousAccessTokenExpiresAt() != null
                            && previous.getPreviousAccessTokenExpiresAt().isAfter(OffsetDateTime.now()));
            // Cached only to the end of the grace, so a warm cache cannot stretch it.
            validUntil = session.map(previous -> previous.getPreviousAccessTokenExpiresAt().toInstant()).orElse(null);
        }
        if (session.isEmpty()) {
            return Optional.empty();
        }
        List<UserRoleAssignment> assignments = activeAssignments(session.get().getUser());
        ErgPrincipal principal = principal(session.get(), assignments);
        if (principalCache != null) {
            principalCache.put(tokenHash, principal, endOfFirstGrant(assignments, validUntil), epoch);
        }
        return Optional.of(principal);
    }

    /** A cached principal must not outlive the access token or the session it was loaded from. */
    private Instant validUntil(AuthSession session) {
        OffsetDateTime until = session.getExpiresAt();
        OffsetDateTime accessExpiry = session.getAccessTokenExpiresAt();
        if (accessExpiry != null && accessExpiry.isBefore(until)) {
            until = accessExpiry;
        }
        return until.toInstant();
    }

    /**
     * Resolves the tenant from the server-side session row keyed by the opaque
     * access-token hash. A token must map to exactly one active session; an
     * absent or ambiguous result is rejected instead of falling back to the
     * default ERG tenant.
     */
    @Transactional(readOnly = true)
    public Optional<String> resolveTenantId(String bearerToken) {
        if (tenantResolver != null) {
            if (bearerToken == null || bearerToken.isBlank()) {
                return Optional.empty();
            }
            String tokenHash = tokenService.hashToken(bearerToken.trim());
            if (unknownTokens.getIfPresent(tokenHash) != null) {
                return Optional.empty();
            }
            String knownTenant = tokenTenants.getIfPresent(tokenHash);
            if (knownTenant != null) {
                return Optional.of(knownTenant);
            }
            Optional<String> resolved = tenantResolver.resolve(tokenHash);
            resolved.ifPresentOrElse(tenant -> tokenTenants.put(tokenHash, tenant),
                    () -> unknownTokens.put(tokenHash, Boolean.TRUE));
            return resolved;
        }
        return uniqueSession(bearerToken, false).map(AuthSession::getTenantId);
    }

    public Optional<ErgPrincipal> fromBearerToken(String bearerToken) {
        return resolveTenantId(bearerToken).flatMap(tenantId -> {
            try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(
                    AuthenticatedTenant.require(tenantId), null, null))) {
                return fromBearerToken(bearerToken, tenantId);
            }
        });
    }

    public String cacheTokenHash(String bearerToken) {
        return bearerToken == null || bearerToken.isBlank() ? "" : tokenService.hashToken(bearerToken.trim());
    }

    @Autowired(required = false)
    void setTeacherClassScopes(TeacherClassScopeProvider teacherClassScopes) {
        this.teacherClassScopes = teacherClassScopes;
    }

    @Autowired(required = false)
    void setPrincipalCache(PrincipalCache principalCache) {
        this.principalCache = principalCache;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setUserRoleAssignmentRepository(UserRoleAssignmentRepository userRoleAssignmentRepository) {
        this.userRoleAssignmentRepository = userRoleAssignmentRepository;
    }

    @Autowired(required = false)
    void setEffectiveGrants(EffectiveGrants effectiveGrants) {
        this.effectiveGrants = effectiveGrants;
    }

    private EffectiveGrants grants() {
        return effectiveGrants == null ? new EffectiveGrants(userRoleAssignmentRepository) : effectiveGrants;
    }

    @Transactional(readOnly = true)
    public Optional<String> authenticationFailureCode(String bearerToken, String tenantId) {
        if (bearerToken == null || bearerToken.isBlank()) {
            return Optional.empty();
        }
        Optional<String> resolved = authenticationFailureCode(bearerToken);
        String requestedTenantId = SecurityUtils.trimToNull(tenantId);
        return requestedTenantId == null
                ? resolved
                : resolved.filter(code -> matchesRequestedTenant(bearerToken, requestedTenantId));
    }

    /** Resolves a revoked-session diagnostic without a client tenant lookup key. */
    @Transactional(readOnly = true)
    public Optional<String> authenticationFailureCode(String bearerToken) {
        if (tenantResolver != null) {
            return Optional.empty();
        }
        return uniqueSession(bearerToken, true)
                .filter(session -> session.getRevokedAt() != null)
                .map(AuthSession::getRevokedReason)
                .map(this::authenticationFailureCodeForReason)
                .filter(java.util.Objects::nonNull);
    }

    private boolean matchesRequestedTenant(String bearerToken, String requestedTenantId) {
        return fromBearerToken(bearerToken)
                .map(principal -> requestedTenantId.equals(principal.tenantId()))
                .orElseGet(() -> uniqueSession(bearerToken, true)
                        .map(session -> requestedTenantId.equals(session.getTenantId()))
                        .orElse(false));
    }

    private Optional<AuthSession> uniqueSession(String bearerToken, boolean includeRevoked) {
        if (bearerToken == null || bearerToken.isBlank()) {
            return Optional.empty();
        }
        List<AuthSession> sessions = sessionRepository.findByAccessTokenHash(tokenService.hashToken(bearerToken.trim()));
        if (sessions == null || sessions.isEmpty()) {
            return Optional.empty();
        }
        List<AuthSession> candidates = sessions.stream()
                .filter(session -> session != null && (includeRevoked || active(session)))
                .filter(session -> session.getTenantId() != null && !session.getTenantId().isBlank())
                // Entity graphs may repeat the same session row for each
                // fetched role/permission. Collapse those duplicates before
                // applying the ambiguity check; distinct session IDs remain
                // fail-closed.
                .distinct()
                .toList();
        return candidates.size() == 1 ? Optional.of(candidates.get(0)) : Optional.empty();
    }

    private String authenticationFailureCodeForReason(String reason) {
        if ("session_replaced".equalsIgnoreCase(reason)) {
            return "AUTH_SESSION_REPLACED";
        }
        if ("status_changed_inactive".equalsIgnoreCase(reason)) {
            return "ACCOUNT_DISABLED";
        }
        return null;
    }

    private boolean active(AuthSession session) {
        OffsetDateTime now = OffsetDateTime.now();
        // Short-lived access token expiry is the primary gate; sessions issued before this column
        // existed have a null value and fall back to the session-level expiry so a deploy doesn't
        // log everyone out mid-session.
        OffsetDateTime accessExpiry = session.getAccessTokenExpiresAt();
        return (accessExpiry == null || accessExpiry.isAfter(now)) && sessionUsable(session);
    }

    /** Session-level gate shared by the current token and the just-rotated one. */
    private boolean sessionUsable(AuthSession session) {
        User user = session.getUser();
        OffsetDateTime now = OffsetDateTime.now();
        return session.getRevokedAt() == null
                && session.getExpiresAt() != null
                && session.getExpiresAt().isAfter(now)
                && user != null
                && "ACTIVE".equalsIgnoreCase(user.getStatus());
    }

    /** A role given until a date stops at that date, not when the cached principal happens to be rebuilt. */
    private static Instant endOfFirstGrant(List<UserRoleAssignment> assignments, Instant validUntil) {
        Instant until = validUntil;
        for (UserRoleAssignment assignment : assignments) {
            OffsetDateTime expiresAt = assignment.getExpiresAt();
            if (expiresAt != null && (until == null || expiresAt.toInstant().isBefore(until))) {
                until = expiresAt.toInstant();
            }
        }
        return until;
    }

    private ErgPrincipal principal(AuthSession session) {
        return principal(session, activeAssignments(session.getUser()));
    }

    private ErgPrincipal principal(AuthSession session, List<UserRoleAssignment> assignments) {
        User user = session.getUser();
        List<String> roles = EffectivePermissionResolver.roleNames(user, assignments);
        EffectivePermissionResolver.Result resolved = grants().resolve(user, assignments);
        PermissionEnvelope permissions = new PermissionEnvelope(resolved.granted(), resolved.denied());
        List<String> managedEducationUnitIds = managedEducationUnitIds(user, roles, permissions, assignments);
        Map<String, Object> attributes = new LinkedHashMap<>();
        if (!managedEducationUnitIds.contains("*") && grants().directorSeesWholeTenant(user, assignments)) {
            // Reading reach only. timekeeping.approve, the director's one write, also sends class-log reminders by school:
            // those keep the schools the account had before.
            attributes.put(AccessScopeAssembler.WRITABLE_EDUCATION_UNIT_IDS, managedEducationUnitIds);
            managedEducationUnitIds = List.of("*");
        }
        // Whoever runs every school also acts in every class of it, teaching or not: the training office assigns work
        // for a teacher who forgot (owner decision 24/11/2026, replaces the teacher-only rule of 16/11).
        List<String> managedClassIds = managedEducationUnitIds.contains("*")
                ? List.of("*") : classIds(user, session.getTenantId(), permissions, assignments, managedEducationUnitIds);
        attributes.put("assignedScopeIds", assignedScopeIds(assignments));
        if (!WorkspaceCapabilityMapper.isPlatformWide(roles, permissions.granted(), permissions.denied())) {
            GrantReach.attribute(reachPerGrant(user, session.getTenantId(), assignments))
                    .ifPresent(reach -> attributes.put(GrantReach.ATTRIBUTE, reach));
        }
        String administrator = EnteredSession.administratorOf(session.getDeviceId());
        if (administrator != null) {
            attributes.put(EnteredSession.BY, administrator);
            attributes.put(EnteredSession.BY_NAME, session.getDeviceName() == null ? "" : session.getDeviceName());
        }
        attributes.put("lifecycleRestricted", !StudentAccountPolicy.isStudentOnly(roles, permissions.granted(), permissions.denied())
                && isLifecycleRestricted(user));
        return ErgPrincipal.authenticated(
                user.getId(),
                session.getSessionId(),
                session.getTenantId(),
                roles,
                permissions.granted(),
                permissions.denied(),
                effectivePortals(roles, permissions),
                blankToDefault(user.getAccountType(), "erg"),
                permissions.granted().contains("*") ? "admin" : "user",
                AccessScopeAssembler.mergeLegacyAttributes(attributes, AccessScopeSet.legacy(managedEducationUnitIds, managedClassIds, null, null))
        );
    }

    /**
     * Where each grant counts. Everything held outside the access console stays one entry with the reach the account
     * would have without the console, so nothing changes for the roles in use before it; each console grant is its own.
     */
    private List<GrantReach.Entry> reachPerGrant(User user, String tenantId, List<UserRoleAssignment> assignments) {
        List<UserRoleAssignment> console = assignments.stream()
                .filter(grant -> JobRoleCatalog.isConsoleOnly(grant.getRoleId()) && grant.getRole() != null).toList();
        if (console.isEmpty() || user == null) return List.of();
        List<UserRoleAssignment> older = assignments.stream().filter(grant -> !console.contains(grant)).toList();
        List<String> timetable = teacherClassScopes == null ? List.of() : teacherClassScopes.classIds(tenantId, user.getId());
        List<GrantReach.Entry> entries = new ArrayList<>();

        List<String> olderRoles = EffectivePermissionResolver.roleNames(user, older);
        EffectivePermissionResolver.Result olderResolved = grants().resolve(user, older);
        PermissionEnvelope olderPermissions = new PermissionEnvelope(olderResolved.granted(), olderResolved.denied());
        List<String> olderUnits = managedEducationUnitIds(user, olderRoles, olderPermissions, older);
        boolean director = !olderUnits.contains("*") && grants().directorSeesWholeTenant(user, older);
        List<String> olderReach = director ? List.of("*") : olderUnits;
        Set<String> olderClasses = new LinkedHashSet<>(olderReach.contains("*") ? List.of("*") : assignedClassIds(older));
        if (olderPermissions.granted().contains("teacher.workspace.access")) olderClasses.addAll(timetable);
        entries.add(new GrantReach.Entry(olderPermissions.granted(), olderReach, olderClasses, director ? olderUnits : null));

        for (UserRoleAssignment grant : console) {
            Set<String> permissionsOfGrant = grants().permissionsOf(grant.getRole(), tenantId);
            Set<String> units = new LinkedHashSet<>();
            Set<String> classes = new LinkedHashSet<>();
            String scopeId = grant.getScopeId() == null ? "" : grant.getScopeId().trim();
            if ("TENANT".equals(grant.getScopeType())) {
                units.add("*");
                classes.add("*");
            } else if ("CLASS".equals(grant.getScopeType())) {
                if (!scopeId.isEmpty()) classes.add(scopeId);
            } else if (AccessScopeAssembler.isEducationUnitScopeType(grant.getScopeType()) && !scopeId.isEmpty()) {
                units.add(scopeId);
                units.addAll(grants().unitsBelowCenters(tenantId, List.of(grant)));
                if (teacherClassScopes != null) classes.addAll(teacherClassScopes.classIdsOfSchools(tenantId, units));
            }
            if (permissionsOfGrant.contains("teacher.workspace.access")) classes.addAll(timetable);
            entries.add(new GrantReach.Entry(permissionsOfGrant, units, classes, null));
        }
        return entries;
    }

    private boolean isLifecycleRestricted(User user) {
        // Only the temporary password blocks a staff account; phone and recovery email are reminders in Profile.
        return Boolean.TRUE.equals(user.getMustChangePassword());
    }

    private List<String> effectivePortals(
            List<String> roles,
            PermissionEnvelope permissions
    ) {
        return WorkspaceCapabilityMapper.legacyPortalsFor(List.of(), roles, permissions.granted());
    }


    private List<UserRoleAssignment> activeAssignments(User user) {
        if (user == null || user.getId() == null || (effectiveGrants == null && userRoleAssignmentRepository == null)) {
            return List.of();
        }
        return grants().of(
                user.getId(), AuthenticatedTenant.require(user.getTenantId()), OffsetDateTime.now());
    }

    private List<String> assignedScopeIds(List<UserRoleAssignment> assignments) {
        return assignments.stream()
                .filter(assignment -> assignment.getScopeId() != null && !assignment.getScopeId().isBlank())
                .map(UserRoleAssignment::getScopeId)
                .distinct()
                .toList();
    }

    /**
     * Standing CLASS assignments plus, for a teacher, the classes they actually teach. Without the second part a
     * teacher who only has a published timetable could open none of their own classes (BUG-A-028). A role of the access
     * console on a school or centre adds the classes of its schools.
     */
    private List<String> classIds(User user, String tenantId, PermissionEnvelope permissions, List<UserRoleAssignment> assignments,
            List<String> schoolIds) {
        List<String> assigned = assignedClassIds(assignments);
        if (teacherClassScopes == null || user == null) {
            return assigned;
        }
        Set<String> ids = new LinkedHashSet<>(assigned);
        if (permissions.granted().contains("teacher.workspace.access")) {
            ids.addAll(teacherClassScopes.classIds(tenantId, user.getId()));
        }
        if (!schoolIds.isEmpty() && grants().onlyConsoleOpensLms(user, assignments)) {
            ids.addAll(teacherClassScopes.classIdsOfSchools(tenantId, schoolIds));
        }
        return List.copyOf(ids);
    }

    private List<String> assignedClassIds(List<UserRoleAssignment> assignments) {
        return assignments.stream()
                .filter(assignment -> "CLASS".equals(assignment.getScopeType()))
                .map(UserRoleAssignment::getScopeId)
                .filter(scopeId -> scopeId != null && !scopeId.isBlank())
                .distinct()
                .toList();
    }

    private List<String> managedEducationUnitIds(
            User user,
            List<String> roles,
            PermissionEnvelope permissions,
            List<UserRoleAssignment> assignments
    ) {
        if (WorkspaceCapabilityMapper.isPlatformWide(roles, permissions.granted(), permissions.denied())) {
            return List.of("*");
        }
        // Phòng đào tạo runs every school of its own tenant (owner decision 16/11/2026). Every query stays
        // tenant-filtered, and permissions are untouched: this widens the unit scope only.
        if (AccessScopeAssembler.managesWholeTenant(roles)) {
            return List.of("*");
        }
        if (grants().coversWholeTenant(user, assignments)) {
            return List.of("*");
        }
        Set<String> managedIds = new LinkedHashSet<>();
        if (user != null && user.getAccessScopes() != null) {
            user.getAccessScopes().stream()
                    .filter(scope -> scope.getEducationUnitId() != null && !scope.getEducationUnitId().isBlank())
                    .filter(AccessScopeAssembler::appliesToLms)
                    .map(scope -> scope.getEducationUnitId().trim())
                    .forEach(managedIds::add);
        }
        assignments.stream()
                .filter(assignment -> AccessScopeAssembler.isEducationUnitScopeType(assignment.getScopeType()))
                .map(UserRoleAssignment::getScopeId)
                .filter(scopeId -> scopeId != null && !scopeId.isBlank())
                .map(String::trim)
                .forEach(managedIds::add);
        managedIds.addAll(grants().unitsBelowCenters(user == null ? null : user.getTenantId(), assignments));
        return List.copyOf(managedIds);
    }

    private String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private record PermissionEnvelope(List<String> granted, List<String> denied) {
    }
}
