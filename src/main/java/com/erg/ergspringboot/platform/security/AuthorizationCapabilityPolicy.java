package com.erg.ergspringboot.platform.security;

import java.util.List;
import java.util.Locale;
import org.springframework.util.AntPathMatcher;

/**
 * Fail-closed capability and scope policy for a verified principal.
 *
 * <p>Route/domain aliases are accepted only as a lookup key for the required
 * canonical workspace. The principal's legacy {@code portals} field and
 * request headers are never used as a grant.</p>
 */
public final class AuthorizationCapabilityPolicy {

    private static final AntPathMatcher PATHS = new AntPathMatcher();

    /** The /api/v1/lms calls of the erg-system student portal: quiz runtime, portable exam, students/me (STU-03). */
    private static final List<String> LEARNER_LMS_PATHS = List.of(
            "/api/v1/lms/students/me/**",
            "/api/v1/lms/quizzes/*/package",
            "/api/v1/lms/attempts",
            "/api/v1/lms/attempts/import",
            "/api/v1/lms/attempts/*/draft",
            "/api/v1/lms/attempts/*/answers/*",
            "/api/v1/lms/attempts/*/sync",
            "/api/v1/lms/attempts/*/submit");

    public boolean hasWorkspace(ErgPrincipal principal, String requestedPortal) {
        return hasWorkspace(principal, requestedPortal, null);
    }

    /**
     * {@code path} narrows the learner exception to {@link #LEARNER_LMS_PATHS}. Only ErgAuthenticationFilter sees the
     * path, and it rejects every other learner request before authenticating it, so path-less callers keep the coarse check.
     */
    public boolean hasWorkspace(ErgPrincipal principal, String requestedPortal, String path) {
        if (principal == null) {
            return false;
        }
        if (requestedPortal == null || requestedPortal.isBlank()) {
            return true;
        }
        List<String> workspaces = WorkspaceCapabilityMapper.canonicalWorkspacesFromVerifiedGrants(
                principal.roles(), principal.permissions(), principal.deniedPermissions());
        return WorkspaceCapabilityMapper.fromLegacyPortal(requestedPortal)
                .map(capability -> workspaces.contains(capability.name())
                        // Learners play quizzes and submit attempts under /api/v1/lms; each endpoint still checks its permission.
                        // shortcut: matched by the raw URI; a context path would need stripping before the match.
                        || (capability == WorkspaceCapability.TEACHER && workspaces.contains(WorkspaceCapability.STUDENT.name())
                                && (path == null || LEARNER_LMS_PATHS.stream().anyMatch(pattern -> PATHS.match(pattern, path)))))
                .orElse(false);
    }

    public boolean tenantMatches(ErgPrincipal principal, String requestedTenant) {
        if (principal == null || principal.tenantId() == null || principal.tenantId().isBlank()) {
            return false;
        }
        return requestedTenant == null || requestedTenant.isBlank()
                || principal.tenantId().equals(requestedTenant.trim());
    }

    public boolean canAccessScope(ErgPrincipal principal, String scopeType, String scopeId) {
        if (principal == null || !tenantMatches(principal, principal.tenantId())) {
            return false;
        }
        if (isPlatformWide(principal)) {
            return true;
        }
        return AccessScopeAssembler.from(principal).canAccess(scopeType, scopeId);
    }

    /** A wildcard is privileged only when the verified system role is present. */
    public boolean isPlatformWide(ErgPrincipal principal) {
        if (principal == null || principal.roles() == null || principal.permissions() == null) {
            return false;
        }
        return WorkspaceCapabilityMapper.isPlatformWide(
                principal.roles(), principal.permissions(), principal.deniedPermissions());
    }

    public boolean isPermissionWildcardAllowed(ErgPrincipal principal, String grant) {
        return grant != null && "*".equals(normalize(grant)) && isPlatformWide(principal);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
