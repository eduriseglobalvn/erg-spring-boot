package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.catalog.BusinessRoleCatalog;
import com.erg.ergspringboot.authorization.internal.access.AccessException.Code;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.security.AccessScopeAssembler;
import com.erg.ergspringboot.platform.security.AccountActionGuard;
import com.erg.ergspringboot.platform.security.AccountActionGuard.AccountAction;
import com.erg.ergspringboot.platform.security.ExternalAccounts;
import com.erg.ergspringboot.users.persistence.User;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * The rules of handing out access, shared by grants to a person, grants to a group and joining a group. The rules on
 * the account itself come from {@link AccountActionGuard}, the one the older screens use; here each refusal gets the
 * stable code the console shows.
 */
@Component
class AccessRules {

    private final AccountActionGuard guard;
    private final AccessScopes scopes;
    private final AccessReadStore store;

    AccessRules(AccountActionGuard guard, AccessScopes scopes, AccessReadStore store) {
        this.guard = guard;
        this.scopes = scopes;
        this.store = store;
    }

    /** One role in one place until a date, before anyone holds it. */
    record Terms(AccessRole role, String scopeType, String scopeId, OffsetDateTime expiresAt) {
    }

    /** The terms alone: allowed place, existing unit, date ahead, and within the caller's own reach. */
    void checkTerms(AccessCaller caller, Terms terms) {
        if (!AccessScopes.TYPES.contains(terms.scopeType())) throw new AccessException(Code.SCOPE_TYPE_INVALID);
        if (!terms.role().scopeTypes().contains(terms.scopeType())) {
            throw new AccessException(Code.SCOPE_NOT_ALLOWED_FOR_ROLE);
        }
        if (!AccessScopes.TENANT.equals(terms.scopeType())
                && !scopes.exists(caller.tenantId(), terms.scopeType(), terms.scopeId())) {
            throw new AccessException(Code.SCOPE_NOT_FOUND);
        }
        checkReach(caller, terms);
    }

    /** What still counts when only the date moves: a grant made before the place rules existed keeps its place. */
    void checkReach(AccessCaller caller, Terms terms) {
        if (terms.expiresAt() != null && !terms.expiresAt().isAfter(OffsetDateTime.now())) {
            throw new AccessException(Code.EXPIRY_IN_PAST);
        }
        caller.requireCovers(terms.role().permissions());
        requireScopeWithinCaller(caller, terms.scopeType(), terms.scopeId());
    }

    /** What the terms mean for each person they would reach. */
    void checkPeople(AccessCaller caller, Terms terms, Collection<User> people, boolean confirmExternalWrite) {
        for (User person : people) {
            requireNotSelf(caller, person.getId());
            if (ExternalAccounts.isExternal(person.getAccountType())) {
                if (terms.expiresAt() == null) throw new AccessException(Code.EXPIRY_REQUIRED_FOR_EXTERNAL);
                if (!terms.role().viewOnly() && !(confirmExternalWrite && caller.platformWide())) {
                    throw new AccessException(Code.WRITE_ROLE_FOR_EXTERNAL);
                }
            }
            requireMayActOn(caller, person.getId());
            Set<String> after = new LinkedHashSet<>(guard.currentRoleIds(caller.principal(), person.getId()));
            after.add(terms.role().id());
            requireCombination(after);
        }
    }

    void requireCombination(Collection<String> roleIds) {
        try {
            AccountActionGuard.assertRoleCombination(roleIds);
        } catch (BadRequestException conflict) {
            throw new AccessException(Code.EXCLUSIVE_ROLE_CONFLICT);
        }
    }

    void requireNotSelf(AccessCaller caller, String userId) {
        if (caller.userId().equals(userId)) throw new AccessException(Code.SELF_GRANT_NOT_ALLOWED);
    }

    /** Everything the person holds now lies within what the caller holds. */
    void requireMayActOn(AccessCaller caller, String userId) {
        try {
            guard.assertCanActOn(caller.principal(), userId, AccountAction.ASSIGN_ROLE);
        } catch (ForbiddenException beyond) {
            throw new AccessException(Code.GRANT_EXCEEDS_OWN_ACCESS);
        }
    }

    /**
     * Refuses a change after which nobody would keep Admin hệ thống. {@code goneGrants} are the grants that end;
     * {@code group} with {@code member} is a membership that ends ({@code member} null: the whole group).
     */
    void requireAdminLeft(String tenantId, Collection<String> goneGrants, String group, String member) {
        String admin = BusinessRoleCatalog.SUPER_ADMIN;
        if (store.lastingHolders(tenantId, admin, List.of(), null, null)
                > store.lastingHolders(tenantId, admin, goneGrants, group, member)
                && store.lastingHolders(tenantId, admin, goneGrants, group, member) == 0) {
            throw new AccessException(Code.LAST_ADMIN);
        }
    }

    /** Someone who manages certain centres or schools hands out access inside them only, never for the whole tenant. */
    void requireScopeWithinCaller(AccessCaller caller, String scopeType, String scopeId) {
        if (caller.platformWide()) return;
        List<String> units = AccessScopeAssembler.values(caller.principal(), AccessScopeAssembler.MANAGED_EDUCATION_UNIT_IDS);
        List<String> classes = AccessScopeAssembler.values(caller.principal(), AccessScopeAssembler.MANAGED_CLASS_IDS);
        if (units.contains("*") || (units.isEmpty() && classes.isEmpty())) return;
        Set<String> reach = new HashSet<>(units);
        boolean inside = AccessScopes.CLASS.equals(scopeType) && classes.contains(scopeId)
                || !AccessScopes.TENANT.equals(scopeType)
                && scopes.selfAndAncestors(caller.tenantId(), scopeType, scopeId).stream().anyMatch(reach::contains);
        if (!inside) throw new AccessException(Code.GRANT_EXCEEDS_OWN_ACCESS);
    }
}
