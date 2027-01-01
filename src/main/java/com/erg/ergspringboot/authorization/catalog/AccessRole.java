package com.erg.ergspringboot.authorization.catalog;

import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog.JobRole;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog.ActionDef;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * One role as a tenant sees it: a job role with that tenant's switches applied, or a role the tenant made.
 * {@code label} is the job title people read; {@code shortLabel} is the name the older account screens use.
 * {@code defaults} is what the role gives before the switches (for a custom role the same as {@code permissions}).
 */
public record AccessRole(String id, String code, String label, String shortLabel, String description, List<String> canDo,
                         List<String> cannotDo, Kind kind, List<String> scopeTypes, boolean exclusive, String basedOn,
                         Set<String> defaults, Set<String> permissions, long version, OffsetDateTime updatedAt) {

    /** LOCKED holds {@code *} and is never edited; BUILT_IN is a job role; CUSTOM was made in the console. */
    public enum Kind { LOCKED, BUILT_IN, CUSTOM }

    /**
     * Rights of kind WORKSPACE that still write something other people see (tickets, submissions, punches). Editing
     * one's own account is not among them.
     */
    private static final Set<String> WRITES_OUTSIDE_SUA = Set.of("*", "support.ticket.manage", "timekeeping.self",
            "lms.assignment.submit", "lms.quiz.play", "lms.games.play", "elearning.discussion.write_self");

    /** A job role with the permissions it has in one tenant and that tenant's version of it. */
    public static AccessRole builtIn(JobRole job, Set<String> permissions, long version, OffsetDateTime updatedAt) {
        BusinessRole role = job.role();
        return new AccessRole(role.id(), role.code(), job.position(), role.label(), role.description(), role.canDo(),
                role.cannotDo(), role.permissions().contains("*") ? Kind.LOCKED : Kind.BUILT_IN, job.scopeTypes(),
                role.exclusive(), null, role.permissions(), permissions, version, updatedAt);
    }

    /** A job role as defined, before any tenant changed it. */
    public static AccessRole builtIn(JobRole job) {
        return builtIn(job, job.role().permissions(), 0, null);
    }

    /** References of the switches that are on. */
    public Set<String> actions() {
        return switchesOn(permissions);
    }

    /** How many switches differ from the default. */
    public int adjusted() {
        Set<String> now = actions();
        Set<String> before = switchesOn(defaults);
        return (int) ResourceCatalog.actionsByRef().keySet().stream()
                .filter(ref -> now.contains(ref) != before.contains(ref)).count();
    }

    /** View only: may be given to someone outside the company without a second confirmation. */
    public boolean viewOnly() {
        return permissions.stream().noneMatch(AccessRole::writes);
    }

    public static boolean writes(String permission) {
        return WRITES_OUTSIDE_SUA.contains(permission)
                || PermissionCatalog.kindOf(permission).filter(kind -> kind == PermissionKind.SUA).isPresent();
    }

    /** A switch is on when the set holds every permission behind it, by name or through a wider older name. */
    public static boolean on(Set<String> permissions, ActionDef action) {
        return PermissionUmbrellas.holdsAll(permissions, action.permissions());
    }

    public static Set<String> switchesOn(Set<String> permissions) {
        Set<String> refs = new LinkedHashSet<>();
        ResourceCatalog.actionsByRef().forEach((ref, action) -> {
            if (on(permissions, action)) refs.add(ref);
        });
        return refs;
    }

    /**
     * The permission set after the switches are moved to {@code wanted}. Only switches that move are touched, so names
     * without a switch and half-held switches stay as they were.
     */
    public static Set<String> withSwitches(Set<String> permissions, Collection<String> wanted) {
        Set<String> result = new TreeSet<>(permissions);
        for (Map.Entry<String, ActionDef> entry : ResourceCatalog.actionsByRef().entrySet()) {
            if (on(permissions, entry.getValue()) && !wanted.contains(entry.getKey())) {
                for (String name : entry.getValue().permissions()) result = PermissionUmbrellas.without(result, name);
            }
        }
        for (Map.Entry<String, ActionDef> entry : ResourceCatalog.actionsByRef().entrySet()) {
            if (wanted.contains(entry.getKey()) && !on(result, entry.getValue())) {
                result.addAll(entry.getValue().permissions());
            }
        }
        return result;
    }
}
