package com.erg.ergspringboot.platform.security;

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * One tenant's switches of the built-in roles: per role id, the permissions added to and taken from the catalog set.
 * A role that holds {@code *} is never adjusted.
 */
public final class RoleAdjustments {

    public static final RoleAdjustments NONE = new RoleAdjustments(Map.of(), Map.of());

    private final Map<String, Set<String>> granted;
    private final Map<String, Set<String>> revoked;

    private RoleAdjustments(Map<String, Set<String>> granted, Map<String, Set<String>> revoked) {
        this.granted = granted;
        this.revoked = revoked;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** The names a role really gives in this tenant, normalised (trimmed, lower case) and sorted. */
    public Set<String> apply(String roleId, Collection<String> names) {
        Set<String> result = new TreeSet<>();
        for (String name : names) {
            String normalized = EffectivePermissionResolver.normalize(name);
            if (normalized != null) result.add(normalized);
        }
        if (result.contains("*") || roleId == null) return result;
        result.removeAll(revoked.getOrDefault(roleId, Set.of()));
        result.addAll(granted.getOrDefault(roleId, Set.of()));
        return result;
    }

    public static final class Builder {
        private final Map<String, Set<String>> granted = new HashMap<>();
        private final Map<String, Set<String>> revoked = new HashMap<>();

        public Builder grant(String roleId, String permission) {
            granted.computeIfAbsent(roleId, key -> new TreeSet<>()).add(permission.trim().toLowerCase(Locale.ROOT));
            return this;
        }

        public Builder revoke(String roleId, String permission) {
            revoked.computeIfAbsent(roleId, key -> new TreeSet<>()).add(permission.trim().toLowerCase(Locale.ROOT));
            return this;
        }

        public RoleAdjustments build() {
            return new RoleAdjustments(Map.copyOf(granted), Map.copyOf(revoked));
        }
    }
}
