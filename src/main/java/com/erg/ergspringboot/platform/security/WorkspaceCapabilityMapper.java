package com.erg.ergspringboot.platform.security;

import java.util.Locale;
import java.util.Optional;
import java.util.List;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

public final class WorkspaceCapabilityMapper {
    private WorkspaceCapabilityMapper() {}

    public static Optional<WorkspaceCapability> fromLegacyPortal(String portal) {
        if (portal == null) return Optional.empty();
        return switch (portal.trim().toLowerCase(Locale.ROOT)) {
            case "admin", "lcms" -> Optional.of(WorkspaceCapability.ADMIN);
            case "lms" -> Optional.of(WorkspaceCapability.TEACHER);
            case "elearning" -> Optional.of(WorkspaceCapability.STUDENT);
            case "crm" -> Optional.of(WorkspaceCapability.CRM);
            case "ams" -> Optional.of(WorkspaceCapability.AMS);
            default -> Optional.empty();
        };
    }

    public static List<String> canonicalWorkspaces(List<String> portals) {
        return canonicalWorkspaces(portals, List.of(), List.of());
    }

    /**
     * Projects authenticated, server-derived claims into the public workspace
     * vocabulary. Unknown values are ignored. Every workspace is projected only for a
     * platform-wide principal ({@link #isPlatformWide}); no client-controlled token
     * grants access.
     */
    public static List<String> canonicalWorkspaces(
            List<String> portals,
            List<String> roles,
            List<String> permissions
    ) {
        Set<WorkspaceCapability> capabilities = EnumSet.noneOf(WorkspaceCapability.class);
        if (isPlatformWide(roles, permissions, List.of())) {
            capabilities.addAll(EnumSet.allOf(WorkspaceCapability.class));
        } else {
            if (portals != null) {
                portals.stream().map(WorkspaceCapabilityMapper::fromLegacyPortal)
                        .flatMap(Optional::stream).forEach(capabilities::add);
            }
            addTokens(capabilities, permissions);
        }
        return capabilities.stream().map(Enum::name).sorted().toList();
    }

    /**
     * Derives workspace capabilities exclusively from verified server-side role
     * and permission grants. Legacy portal values are deliberately not accepted
     * here because they are a representation hint, not authority.
     */
    public static List<String> canonicalWorkspacesFromVerifiedGrants(
            List<String> roles,
            List<String> permissions,
            List<String> deniedPermissions) {
        Set<WorkspaceCapability> capabilities = EnumSet.noneOf(WorkspaceCapability.class);
        if (isPlatformWide(roles, permissions, deniedPermissions)) {
            capabilities.addAll(EnumSet.allOf(WorkspaceCapability.class));
        } else {
            addTokens(capabilities, permissions);
        }
        removeDenied(capabilities, deniedPermissions);
        return capabilities.stream().map(Enum::name).sorted().toList();
    }

    /**
     * Keeps the old portal projection available while callers migrate to
     * canonical workspace names. This is a representation adapter, not an
     * authorization check.
     */
    public static List<String> legacyPortalsFor(
            List<String> portals,
            List<String> roles,
            List<String> permissions
    ) {
        if (isPlatformWide(roles, permissions, List.of())) {
            return List.of("*");
        }
        Set<String> legacy = new LinkedHashSet<>();
        for (String workspace : canonicalWorkspaces(portals, roles, permissions)) {
            switch (workspace) {
                case "ADMIN" -> legacy.add("lcms");
                case "TEACHER" -> legacy.add("lms");
                case "STUDENT" -> legacy.add("elearning");
                case "CRM" -> legacy.add("crm");
                case "AMS" -> legacy.add("ams");
                default -> { }
            }
        }
        return legacy.stream().sorted().toList();
    }

    private static void addTokens(Set<WorkspaceCapability> capabilities, List<String> values) {
        if (values == null) return;
        values.stream()
                .map(WorkspaceCapabilityMapper::fromWorkspaceAccess)
                .flatMap(Optional::stream)
                .forEach(capabilities::add);
    }

    private static void removeDenied(Set<WorkspaceCapability> capabilities, List<String> deniedPermissions) {
        if (deniedPermissions == null) return;
        deniedPermissions.stream()
                .map(WorkspaceCapabilityMapper::fromWorkspaceAccess)
                .flatMap(Optional::stream)
                .forEach(capabilities::remove);
        if (containsNormalized(deniedPermissions, "*")) {
            capabilities.clear();
        }
    }

    /**
     * The single meaning of a privileged {@code *} (P3-1): a verified system role holds it and nothing
     * denies it. Any other {@code *}, including a client-sent portal value, grants no workspace.
     */
    public static boolean isPlatformWide(List<String> roles, List<String> permissions, List<String> deniedPermissions) {
        return containsNormalized(roles, "system.super_admin")
                && containsNormalized(permissions, "*")
                && !containsNormalized(deniedPermissions, "*");
    }

    private static boolean containsNormalized(List<String> values, String... expected) {
        if (values == null) return false;
        Set<String> wanted = Set.of(expected);
        return values.stream().filter(value -> value != null)
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .anyMatch(wanted::contains);
    }


    /** A workspace is opened only by its own {@code *.workspace.access} permission; no role or prefix guessing. */
    private static Optional<WorkspaceCapability> fromWorkspaceAccess(String value) {
        if (value == null) return Optional.empty();
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "admin.workspace.access" -> Optional.of(WorkspaceCapability.ADMIN);
            case "teacher.workspace.access" -> Optional.of(WorkspaceCapability.TEACHER);
            case "student.workspace.access" -> Optional.of(WorkspaceCapability.STUDENT);
            case "crm.workspace.access" -> Optional.of(WorkspaceCapability.CRM);
            case "ams.workspace.access" -> Optional.of(WorkspaceCapability.AMS);
            default -> Optional.empty();
        };
    }
}
