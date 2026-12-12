package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.platform.security.AuthenticatedTenant;
import com.erg.ergspringboot.platform.security.ErgPolicyService;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class AmsActors {

    private static final List<String> FINANCE = List.of("ams.finance", "*");

    private final ErgPolicyService policy;
    private final UserDirectoryPort users;

    AmsActors(ErgPolicyService policy, UserDirectoryPort users) {
        this.policy = policy;
        this.users = users;
    }

    public Actor of(ErgPrincipal principal) {
        String tenant = AuthenticatedTenant.require(principal.tenantId());
        return new Actor(tenant, principal.userId(), policy.isAllowedAny(principal, null, tenant, FINANCE));
    }

    /** Display name written into history rows; falls back to the user id. */
    String nameOf(Actor actor) {
        return users.findByTenantIdAndIds(actor.tenantId(), List.of(actor.userId())).stream().findFirst()
                .map(UserAccountProjection::fullName).filter(n -> n != null && !n.isBlank())
                .orElse(actor.userId());
    }
}
