package com.erg.ergspringboot.platform.security;

import java.util.List;
import java.util.function.Supplier;
import com.erg.ergspringboot.authorization.AuthorizationOperations;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

@Component
public class PermissionAuthorizationManager {

    private final AuthorizationOperations authorization;

    public PermissionAuthorizationManager(AuthorizationOperations authorization) {
        this.authorization = authorization;
    }

    public AuthorizationDecision require(
            String permission,
            Supplier<? extends Authentication> authenticationSupplier,
            RequestAuthorizationContext context
    ) {
        Authentication authentication = authenticationSupplier.get();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken || !authentication.isAuthenticated()) {
            return new AuthorizationDecision(false);
        }
        if (!(authentication.getPrincipal() instanceof ErgPrincipal principal)) {
            return new AuthorizationDecision(false);
        }
        String portal = null; // permissions decide access; the portal is not derived from the path
        boolean allowed = authorization.isAllowed(principal, permission, portal, principal.tenantId());
        if (allowed) GrantReach.open(principal, List.of(permission));
        return new AuthorizationDecision(allowed);
    }

    public AuthorizationDecision requireAny(
            Supplier<? extends Authentication> authenticationSupplier,
            RequestAuthorizationContext context,
            List<String> permissions
    ) {
        Authentication authentication = authenticationSupplier.get();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken || !authentication.isAuthenticated()) {
            return new AuthorizationDecision(false);
        }
        if (!(authentication.getPrincipal() instanceof ErgPrincipal principal)) {
            return new AuthorizationDecision(false);
        }
        String portal = null; // permissions decide access; the portal is not derived from the path
        boolean allowed = authorization.isAllowedAny(principal, portal, principal.tenantId(), permissions);
        if (allowed) GrantReach.open(principal, permissions);
        return new AuthorizationDecision(allowed);
    }
}
