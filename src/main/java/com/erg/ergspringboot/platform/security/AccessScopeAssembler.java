package com.erg.ergspringboot.platform.security;

import com.erg.ergspringboot.users.persistence.organization.UserAccessScope;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Compatibility boundary between legacy principal attributes and {@link AccessScopeSet}. */
public final class AccessScopeAssembler {

    public static final String MANAGED_EDUCATION_UNIT_IDS = "managedEducationUnitIds";
    /** Present only for an account that looks at more schools than it may act on; see {@link #writableUnitIds}. */
    public static final String WRITABLE_EDUCATION_UNIT_IDS = "writableEducationUnitIds";
    public static final String MANAGED_CLASS_IDS = "managedClassIds";
    public static final String CURRENT_EDUCATION_UNIT_ID = "currentEducationUnitId";
    public static final String CURRENT_CLASS_ID = "currentClassId";

    private AccessScopeAssembler() {
    }

    private static final java.util.Set<String> EDUCATION_UNIT_SCOPE_TYPES = java.util.Set.of(
            "SCHOOL", "CENTER", "SYSTEM", "ORGANIZATION");

    /**
     * The one rule for which role-assignment scope types name an education unit; shared by
     * request authorization (ErgPrincipalService) and session bootstrap (SessionService).
     */
    public static boolean isEducationUnitScopeType(String scopeType) {
        return scopeType != null
                && EDUCATION_UNIT_SCOPE_TYPES.contains(scopeType.trim().toUpperCase(java.util.Locale.ROOT));
    }
    public static final String CLASS_MANAGE_PERMISSION = "lms.class.manage";

    /**
     * Phòng đào tạo runs every school of its own tenant (owner decision 16/11/2026). The one rule, shared by
     * request authorization and notification campaigns. It widens the unit scope only, never permissions.
     */
    public static boolean managesWholeTenant(Collection<String> roleNames) {
        return roleNames != null && roleNames.stream().anyMatch("pdt_operator"::equalsIgnoreCase);
    }

    /**
     * The one rule for unit-scoped admins: whoever holds {@code lms.class.manage} manages their units and every
     * descendant, never the whole tenant. Shared by session bootstrap and notification campaigns.
     */
    public static boolean isEducationUnitAdmin(Collection<String> permissions) {
        return permissions != null && permissions.contains(CLASS_MANAGE_PERMISSION);
    }

    /**
     * The one rule for whether a legacy access scope grants LMS reach: no module list, the
     * {@code *} wildcard, or a list naming {@code lms}. Shared by ErgPrincipalService,
     * OidcPrincipalBridgeFilter and session bootstrap (SessionService).
     */
    public static boolean appliesToLms(UserAccessScope scope) {
        String modules = scope.getModules() == null ? "" : scope.getModules().trim().toLowerCase(java.util.Locale.ROOT);
        return modules.isBlank() || modules.equals("*") || modules.contains("lms");
    }

    public static AccessScopeSet from(ErgPrincipal principal) {
        if (principal == null) return AccessScopeSet.legacy(List.of(), List.of(), null, null);
        // Same rule as the policy: `*` is unlimited only for the Quản trị (super admin) principal.
        if (WorkspaceCapabilityMapper.isPlatformWide(
                principal.roles(), principal.permissions(), principal.deniedPermissions())) {
            return AccessScopeSet.legacy(List.of("*"), List.of("*"), null, null);
        }
        Map<String, Object> attributes = principal.attributes();
        Optional<GrantReach.Narrowed> narrowed = GrantReach.current(principal);
        List<String> educationUnits = narrowed.map(GrantReach.Narrowed::units)
                .orElseGet(() -> values(attributes, MANAGED_EDUCATION_UNIT_IDS));
        List<String> classes = narrowed.map(GrantReach.Narrowed::classes).orElseGet(() -> values(attributes, MANAGED_CLASS_IDS));
        return AccessScopeSet.legacy(
                educationUnits,
                classes,
                selection(string(attributes, CURRENT_EDUCATION_UNIT_ID), educationUnits),
                selection(string(attributes, CURRENT_CLASS_ID), classes));
    }

    public static Map<String, Object> toLegacyAttributes(AccessScopeSet scopes) {
        AccessScopeSet safeScopes = scopes == null
                ? AccessScopeSet.legacy(List.of(), List.of(), null, null)
                : scopes;
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put(MANAGED_EDUCATION_UNIT_IDS,
                safeScopes.managedIds(AccessScopeSet.EDUCATION_UNIT));
        attributes.put(MANAGED_CLASS_IDS, safeScopes.managedIds(AccessScopeSet.CLASS));
        safeScopes.currentId(AccessScopeSet.EDUCATION_UNIT)
                .ifPresent(value -> attributes.put(CURRENT_EDUCATION_UNIT_ID, value));
        safeScopes.currentId(AccessScopeSet.CLASS)
                .ifPresent(value -> attributes.put(CURRENT_CLASS_ID, value));
        return Map.copyOf(attributes);
    }

    public static Map<String, Object> mergeLegacyAttributes(
            Map<String, ?> baseAttributes,
            AccessScopeSet scopes
    ) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (baseAttributes != null) merged.putAll(baseAttributes);
        merged.putAll(toLegacyAttributes(scopes));
        return Map.copyOf(merged);
    }

    /** The schools a write may touch when the account's reading reach is wider; empty when both are the same. */
    public static Optional<List<String>> writableUnitIds(ErgPrincipal principal) {
        Optional<GrantReach.Narrowed> narrowed = GrantReach.current(principal);
        if (narrowed.isPresent()) return narrowed.get().writableUnits();
        return principal == null || principal.attributes() == null || !principal.attributes().containsKey(WRITABLE_EDUCATION_UNIT_IDS)
                ? Optional.empty() : Optional.of(values(principal, WRITABLE_EDUCATION_UNIT_IDS));
    }

    /** The schools or classes of the account; within a request let in by a permission, those of the grants that give it. */
    public static List<String> values(ErgPrincipal principal, String key) {
        boolean units = MANAGED_EDUCATION_UNIT_IDS.equals(key);
        if (units || MANAGED_CLASS_IDS.equals(key)) {
            Optional<GrantReach.Narrowed> narrowed = GrantReach.current(principal);
            if (narrowed.isPresent()) return units ? narrowed.get().units() : narrowed.get().classes();
        }
        return values(principal == null ? null : principal.attributes(), key);
    }

    public static String string(ErgPrincipal principal, String key) {
        return string(principal == null ? null : principal.attributes(), key);
    }

    private static List<String> values(Map<String, ?> attributes, String key) {
        if (attributes == null) return List.of();
        Object value = attributes.get(key);
        if (value instanceof Collection<?> collection) {
            List<String> result = new ArrayList<>();
            collection.stream().map(String::valueOf).forEach(result::add);
            return normalized(result);
        }
        return normalized(value == null ? List.of() : Arrays.asList(value.toString().split(",")));
    }

    private static String string(Map<String, ?> attributes, String key) {
        if (attributes == null) return null;
        Object value = attributes.get(key);
        if (value == null) return null;
        String normalized = value.toString().trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private static List<String> normalized(Collection<String> values) {
        if (values == null) return List.of();
        return values.stream().map(String::trim).filter(value -> !value.isBlank()).distinct().toList();
    }

    private static String selection(String requested, List<String> managedIds) {
        if (managedIds == null || managedIds.isEmpty()) return null;
        if (requested != null && (managedIds.contains("*") || managedIds.contains(requested))) return requested;
        return managedIds.getFirst();
    }
}
