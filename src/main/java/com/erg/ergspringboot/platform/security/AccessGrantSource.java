package com.erg.ergspringboot.platform.security;

import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;

/** What the authorization module adds to the direct grants of an account; implemented there, read by {@link EffectiveGrants}. */
public interface AccessGrantSource {

    /**
     * The active grants of the groups these users belong to, one transient (never persisted) assignment per user and
     * grant, with the role and its permissions loaded.
     */
    List<UserRoleAssignment> groupGrants(String tenantId, Collection<String> userIds, OffsetDateTime now);

    /** The tenant's switches of the built-in roles. */
    RoleAdjustments adjustments(String tenantId);

    /** Every unit below the given ones, at any depth, inside the tenant. */
    List<String> unitsBelow(String tenantId, Collection<String> unitIds);
}
