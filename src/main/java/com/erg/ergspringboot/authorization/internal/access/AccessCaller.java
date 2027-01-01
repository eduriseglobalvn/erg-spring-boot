package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.PermissionUmbrellas;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.security.AuthorizationCapabilityPolicy;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.SecurityUtils;
import com.erg.ergspringboot.users.UserAuditContext;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The signed-in person behind an access-console call: whose tenant it is, and how far they may hand out access. */
public record AccessCaller(ErgPrincipal principal, UserAuditContext audit) {

    private static final AuthorizationCapabilityPolicy POLICY = new AuthorizationCapabilityPolicy();

    public AccessCaller {
        if (principal == null || principal.userId() == null || principal.userId().isBlank()
                || principal.tenantId() == null || principal.tenantId().isBlank()) {
            throw new ForbiddenException("authenticated principal is required");
        }
    }

    public static AccessCaller current(String requestId, String ipAddress, String userAgent) {
        ErgPrincipal principal = SecurityUtils.requirePrincipal();
        return new AccessCaller(principal, new UserAuditContext(principal.userId(), requestId, ipAddress, userAgent));
    }

    public String tenantId() {
        return principal.tenantId();
    }

    public String userId() {
        return principal.userId();
    }

    /** Holds {@code *} through the system role. */
    public boolean platformWide() {
        return POLICY.isPlatformWide(principal);
    }

    /** Whether the caller holds a permission by name, through a wider one, or as {@code *}. */
    public boolean holds(String permission) {
        return PermissionUmbrellas.holds(Set.copyOf(principal.permissions()), permission);
    }

    /** Nobody hands out a permission they do not have; {@code *} can only come from someone who holds it. */
    public boolean covers(Collection<String> permissions) {
        if (platformWide()) return true;
        List<String> own = principal.permissions().stream().map(name -> name.trim().toLowerCase(Locale.ROOT)).toList();
        Set<String> reach = PermissionUmbrellas.expand(own);
        return permissions.stream().noneMatch("*"::equals) && reach.containsAll(permissions);
    }

    public void requireCovers(Collection<String> permissions) {
        if (!covers(permissions)) throw new AccessException(AccessException.Code.GRANT_EXCEEDS_OWN_ACCESS);
    }
}
