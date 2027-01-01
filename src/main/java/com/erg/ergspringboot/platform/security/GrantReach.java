package com.erg.ergspringboot.platform.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * A permission counts only where its grant was given. The principal keeps one union of schools and classes for the
 * account; an account that holds roles of the access console with different reaches also carries, per grant, what that
 * grant gives and where. When a request is let in by a permission, the schools and classes the request may touch are
 * those of the grants that give that permission, so a role held at school B opens nothing at school A.
 *
 * <p>Accounts whose grants all reach the same place carry no such list and behave exactly as before. Requests let in
 * without a permission (signed-in only) keep the union.</p>
 */
public final class GrantReach {

    /** Principal attribute: list of {@code {p: permissions, u: unit ids, c: class ids, w: writable unit ids?}}. */
    public static final String ATTRIBUTE = "grantReach";
    private static final String REQUEST_KEY = GrantReach.class.getName() + ".narrowed";

    private GrantReach() {
    }

    /** One grant, or everything the account holds outside the access console. */
    public record Entry(Collection<String> permissions, Collection<String> units, Collection<String> classes,
            Collection<String> writableUnits) {

        Map<String, Object> toAttribute() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("p", List.copyOf(permissions));
            map.put("u", normalized(units));
            map.put("c", normalized(classes));
            if (writableUnits != null) map.put("w", normalized(writableUnits));
            return map;
        }
    }

    /** What a request may touch after it was let in by a permission. */
    public record Narrowed(String userId, List<String> units, List<String> classes, Optional<List<String>> writableUnits) {
    }

    /** The attribute value, or empty when every entry reaches the same place (then the union already says it all). */
    public static Optional<List<Map<String, Object>>> attribute(List<Entry> entries) {
        List<Map<String, Object>> maps = entries.stream().filter(entry -> !entry.permissions().isEmpty())
                .map(Entry::toAttribute).toList();
        boolean same = maps.stream().map(map -> List.of(map.get("u"), map.get("c"), String.valueOf(map.get("w"))))
                .distinct().count() <= 1;
        return same ? Optional.empty() : Optional.of(maps);
    }

    /** Called where a permission lets a request in; the latest, most specific check decides. */
    public static void open(ErgPrincipal principal, Collection<String> permissions) {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        if (request == null || principal == null || permissions == null) return;
        narrow(principal, permissions).ifPresent(narrowed ->
                request.setAttribute(REQUEST_KEY, narrowed, RequestAttributes.SCOPE_REQUEST));
    }

    /** Where this one permission counts for the account, whatever let the request in. */
    public static List<String> unitsOf(ErgPrincipal principal, String permission) {
        if (principal == null) return List.of();
        return narrow(principal, List.of(permission)).map(Narrowed::units)
                .orElseGet(() -> normalized(strings(principal.attributes().get(AccessScopeAssembler.MANAGED_EDUCATION_UNIT_IDS))));
    }

    static Optional<Narrowed> current(ErgPrincipal principal) {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        if (request == null || principal == null || !principal.attributes().containsKey(ATTRIBUTE)) return Optional.empty();
        return request.getAttribute(REQUEST_KEY, RequestAttributes.SCOPE_REQUEST) instanceof Narrowed narrowed
                && narrowed.userId().equals(principal.userId()) ? Optional.of(narrowed) : Optional.empty();
    }

    /** Empty when the account has one reach, or when none of its grants gives any of the permissions by name. */
    static Optional<Narrowed> narrow(ErgPrincipal principal, Collection<String> permissions) {
        if (!(principal.attributes().get(ATTRIBUTE) instanceof List<?> entries)) return Optional.empty();
        Set<String> units = new LinkedHashSet<>();
        Set<String> classes = new LinkedHashSet<>();
        Set<String> writable = new LinkedHashSet<>();
        boolean matched = false;
        boolean limitedWrite = false;
        for (Object raw : entries) {
            if (!(raw instanceof Map<?, ?> entry) || !gives(strings(entry.get("p")), permissions)) continue;
            matched = true;
            units.addAll(strings(entry.get("u")));
            classes.addAll(strings(entry.get("c")));
            limitedWrite |= entry.containsKey("w");
            writable.addAll(strings(entry.containsKey("w") ? entry.get("w") : entry.get("u")));
        }
        if (!matched) return Optional.empty();
        return Optional.of(new Narrowed(principal.userId(), normalized(units), normalized(classes),
                limitedWrite ? Optional.of(normalized(writable)) : Optional.empty()));
    }

    private static boolean gives(List<String> held, Collection<String> permissions) {
        List<String> expanded = PrincipalDerived.expand(held);
        return permissions.stream().anyMatch(required -> expanded.stream().anyMatch(grant -> matches(grant, required)));
    }

    /** Same matching as {@link ErgPolicyService}; a bare {@code *} never reaches here (platform-wide accounts carry no list). */
    private static boolean matches(String grant, String required) {
        if (grant.equals(required)) return true;
        if (grant.endsWith(".*")) return required.startsWith(grant.substring(0, grant.length() - 1));
        if (grant.startsWith("*.")) return required.endsWith(grant.substring(1));
        return false;
    }

    private static List<String> strings(Object value) {
        if (!(value instanceof Collection<?> collection)) return List.of();
        List<String> result = new ArrayList<>();
        collection.forEach(item -> result.add(String.valueOf(item)));
        return result;
    }

    private static List<String> normalized(Collection<String> values) {
        if (values == null) return List.of();
        List<String> ids = values.stream().filter(value -> value != null && !value.isBlank()).map(String::trim)
                .distinct().sorted().toList();
        return ids.contains("*") ? List.of("*") : ids;
    }
}
