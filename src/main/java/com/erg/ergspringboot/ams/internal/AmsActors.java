package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.platform.security.AuthenticatedTenant;
import com.erg.ergspringboot.platform.security.ErgPolicyService;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class AmsActors {

    private static final List<String> COST_READ = List.of("ams.cost.read", "ams.finance", "*");
    private static final List<String> COST_EDIT = List.of("ams.cost.edit", "ams.finance", "*");
    private static final List<String> TOTALS = List.of("ams.chart.cost", "ams.cost.read", "ams.finance", "*");
    private static final List<String> ASSET_READ = List.of("ams.asset.read", "ams.read", "ams.manage", "*");
    private static final List<String> SHEETS = List.of("ams.depreciation.export", "ams.admin", "*");

    private final ErgPolicyService policy;
    private final UserRepository users;

    AmsActors(ErgPolicyService policy, UserRepository users) {
        this.policy = policy;
        this.users = users;
    }

    public Actor of(ErgPrincipal principal) {
        String tenant = AuthenticatedTenant.require(principal.tenantId());
        return new Actor(tenant, principal.userId(), new Actor.Rights(has(principal, tenant, COST_READ),
                has(principal, tenant, COST_EDIT), has(principal, tenant, TOTALS), has(principal, tenant, ASSET_READ),
                has(principal, tenant, SHEETS)));
    }

    private boolean has(ErgPrincipal principal, String tenant, List<String> anyOf) {
        return policy.isAllowedAny(principal, null, tenant, anyOf);
    }

    /** Display name written into history rows; falls back to the user id. */
    String nameOf(Actor actor) {
        return users.findById(actor.userId()).map(User::getFullName).filter(n -> n != null && !n.isBlank())
                .orElse(actor.userId());
    }
}
