package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.catalog.BusinessRoleCatalog;
import com.erg.ergspringboot.authorization.internal.access.AccessException.Code;
import com.erg.ergspringboot.authorization.internal.access.AccessReadStore.GrantFilter;
import com.erg.ergspringboot.authorization.internal.access.AccessReadStore.GrantRow;
import com.erg.ergspringboot.authorization.internal.access.AccessRules.Terms;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantStatus;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.PageView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.PrincipalType;
import com.erg.ergspringboot.authorization.persistence.IamGrantNote;
import com.erg.ergspringboot.authorization.persistence.IamGrantNoteRepository;
import com.erg.ergspringboot.authorization.persistence.IamGroupGrant;
import com.erg.ergspringboot.authorization.persistence.IamGroupGrantRepository;
import com.erg.ergspringboot.authorization.persistence.IamGroupRepository;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Giving a role to a person or a group in a place, moving its end date, and taking it back. */
@Service
public class GrantAdminService {

    public record NewGrant(PrincipalType principalType, String principalId, String roleId, String scopeType, String scopeId,
                           OffsetDateTime expiresAt, String reason, boolean confirmExternalWrite) {
    }

    public record GrantQuery(String principalType, String principalId, String roleId, String status,
                             Integer expiringWithinDays) {
    }

    private final AccessGrants grants;
    private final AccessRoles accessRoles;
    private final AccessRules rules;
    private final AccessReadStore store;
    private final AccessWriteLog log;
    private final AccessGroups groups;
    private final IamGroupRepository groupRows;
    private final IamGroupGrantRepository groupGrants;
    private final IamGrantNoteRepository notes;
    private final UserRoleAssignmentRepository assignments;
    private final UserRepository users;

    GrantAdminService(AccessGrants grants, AccessRoles accessRoles, AccessRules rules, AccessReadStore store,
            AccessWriteLog log, AccessGroups groups, IamGroupRepository groupRows, IamGroupGrantRepository groupGrants,
            IamGrantNoteRepository notes, UserRoleAssignmentRepository assignments, UserRepository users) {
        this.grants = grants;
        this.accessRoles = accessRoles;
        this.rules = rules;
        this.store = store;
        this.log = log;
        this.groups = groups;
        this.groupRows = groupRows;
        this.groupGrants = groupGrants;
        this.notes = notes;
        this.assignments = assignments;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public PageView<GrantView> page(String tenantId, GrantQuery query, int page, int size) {
        GrantFilter filter = new GrantFilter(null, upper(query.principalType()),
                blank(query.principalId()) ? null : List.of(query.principalId().trim()),
                blank(query.roleId()) ? null : query.roleId().trim(), upper(query.status()), query.expiringWithinDays());
        return grants.page(tenantId, filter, page, size);
    }

    @Transactional
    public GrantView grant(AccessCaller caller, NewGrant request) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        String scopeType = upper(request.scopeType());
        Terms terms = new Terms(role(tenantId, request.roleId()), scopeType,
                AccessScopes.TENANT.equals(scopeType) || blank(request.scopeId()) ? null : request.scopeId().trim(),
                request.expiresAt());
        boolean toGroup = request.principalType() == PrincipalType.GROUP;
        List<User> people = toGroup ? groupPeople(tenantId, request.principalId()) : List.of(person(tenantId, request.principalId()));
        rules.checkTerms(caller, terms);
        List<GrantRow> held = store.grants(tenantId, toGroup ? GrantFilter.ofGroups(List.of(request.principalId()))
                : GrantFilter.ofUsers(List.of(request.principalId())), 0, 1_000);
        requireNotHeld(held, terms, null);
        if (toGroup) requireGroupCombination(held, terms.role().id());
        rules.checkPeople(caller, terms, people, request.confirmExternalWrite());

        String id = toGroup ? saveGroupGrant(caller, request, terms) : saveUserGrant(caller, request, terms);
        GrantView after = grants.get(tenantId, id);
        record(caller, "ACCESS_GRANT_CREATED", null, after, ids(people), null);
        return after;
    }

    @Transactional
    public GrantView changeExpiry(AccessCaller caller, String grantId, OffsetDateTime expiresAt) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        GrantRow row = row(tenantId, grantId);
        if (row.revokedAt() != null || grantId.startsWith(AccessReadStore.LEGACY_PREFIX)) {
            throw new AccessException(Code.GRANT_NOT_EDITABLE);
        }
        GrantView before = grants.get(tenantId, grantId);
        boolean group = "GROUP".equals(row.principalType());
        List<User> people = group ? groupPeople(tenantId, row.principalId()) : List.of(person(tenantId, row.principalId()));
        Terms terms = new Terms(role(tenantId, row.roleId()), row.scopeType(), row.scopeId(), expiresAt);
        if (expiresAt != null && row.expiresAt() == null && BusinessRoleCatalog.SUPER_ADMIN.equals(row.roleId())) {
            rules.requireAdminLeft(tenantId, List.of(grantId), null, null);
        }
        rules.checkReach(caller, terms);
        requireNotHeld(store.grants(tenantId, group ? GrantFilter.ofGroups(List.of(row.principalId()))
                : GrantFilter.ofUsers(List.of(row.principalId())), 0, 1_000), terms, grantId);
        // A role that edits data was confirmed for this outsider when it was given; the date alone does not reopen that.
        rules.checkPeople(caller, terms, people, true);
        if (group) {
            IamGroupGrant grant = groupGrants.findByIdAndTenantId(grantId, tenantId).orElseThrow(GrantAdminService::missing);
            grant.setExpiresAt(expiresAt);
            groupGrants.saveAndFlush(grant);
        } else {
            UserRoleAssignment assignment = assignment(tenantId, grantId);
            assignment.setExpiresAt(expiresAt);
            assignments.saveAndFlush(assignment);
        }
        GrantView after = grants.get(tenantId, grantId);
        record(caller, "ACCESS_GRANT_EXPIRY_CHANGED", before, after, ids(people), null);
        return after;
    }

    @Transactional
    public void revoke(AccessCaller caller, String grantId, String reason) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        GrantRow row = row(tenantId, grantId);
        if (row.revokedAt() != null) return;
        GrantView before = grants.get(tenantId, grantId);
        boolean group = "GROUP".equals(row.principalType());
        List<User> people = group ? groupPeople(tenantId, row.principalId()) : List.of(person(tenantId, row.principalId()));
        if (BusinessRoleCatalog.SUPER_ADMIN.equals(row.roleId())) {
            rules.requireAdminLeft(tenantId, List.of(grantId), null, null);
        }
        requireMayTakeBack(caller, row);
        for (User person : people) {
            rules.requireNotSelf(caller, person.getId());
            rules.requireMayActOn(caller, person.getId());
        }
        String why = blank(reason) ? null : reason.trim().substring(0, Math.min(reason.trim().length(), 500));
        if (group) {
            groups.revoke(caller, groupGrants.findByIdAndTenantId(grantId, tenantId).orElseThrow(GrantAdminService::missing), why);
        } else if (grantId.startsWith(AccessReadStore.LEGACY_PREFIX)) {
            User person = people.getFirst();
            person.getRoles().removeIf(role -> row.roleId().equals(role.getId()));
            users.saveAndFlush(person);
        } else {
            UserRoleAssignment assignment = assignment(tenantId, grantId);
            assignment.setRevokedAt(OffsetDateTime.now());
            assignment.setRevokedBy(caller.userId());
            assignment.setRevokeReason(why == null ? "revoked by administrator" : why);
            assignments.saveAndFlush(assignment);
        }
        record(caller, "ACCESS_GRANT_REVOKED", before, null, ids(people), why);
    }

    /** Taking a role back follows the same limits as giving it: the role and the place lie within the caller's own. */
    private void requireMayTakeBack(AccessCaller caller, GrantRow row) {
        if (caller.platformWide()) return;
        AccessRole role = accessRoles.find(caller.tenantId(), row.roleId())
                .orElseThrow(() -> new AccessException(Code.GRANT_EXCEEDS_OWN_ACCESS));
        caller.requireCovers(role.permissions());
        rules.requireScopeWithinCaller(caller, row.scopeType(), row.scopeId());
    }

    private String saveUserGrant(AccessCaller caller, NewGrant request, Terms terms) {
        UserRoleAssignment assignment = new UserRoleAssignment();
        assignment.setId(IdGenerator.newId());
        assignment.setUserId(request.principalId());
        assignment.setRoleId(terms.role().id());
        assignment.setTenantId(caller.tenantId());
        assignment.setScopeType(terms.scopeType());
        assignment.setScopeId(terms.scopeId());
        assignment.setExpiresAt(terms.expiresAt());
        assignment.setAssignedBy(caller.userId());
        assignments.saveAndFlush(assignment);
        if (!blank(request.reason())) {
            IamGrantNote note = new IamGrantNote();
            note.setTenantId(caller.tenantId());
            note.setAssignmentId(assignment.getId());
            note.setReason(request.reason().trim());
            notes.saveAndFlush(note);
        }
        return assignment.getId();
    }

    /**
     * Class lists, chat and the timetable find teachers and students by the role on the account itself. A group cannot
     * give those two roles, so those lists never miss anyone.
     */
    private static final java.util.Set<String> PER_PERSON_ROLE_IDS = java.util.Set.of(
            BusinessRoleCatalog.TEACHER, BusinessRoleCatalog.STUDENT, "role_lms_subject_teacher");

    private String saveGroupGrant(AccessCaller caller, NewGrant request, Terms terms) {
        if (PER_PERSON_ROLE_IDS.contains(terms.role().id())) throw new AccessException(Code.ROLE_NOT_FOR_GROUPS);
        IamGroupGrant grant = new IamGroupGrant();
        grant.setId(IdGenerator.newId());
        grant.setTenantId(caller.tenantId());
        grant.setGroupId(request.principalId());
        grant.setRoleId(terms.role().id());
        grant.setScopeType(terms.scopeType());
        grant.setScopeId(terms.scopeId());
        grant.setExpiresAt(terms.expiresAt());
        grant.setGrantedBy(caller.userId());
        grant.setGrantReason(blank(request.reason()) ? null : request.reason().trim());
        groupGrants.saveAndFlush(grant);
        return grant.getId();
    }

    private static void requireNotHeld(List<GrantRow> held, Terms terms, String exceptId) {
        if (held.stream().anyMatch(row -> !row.id().equals(exceptId) && row.roleId().equals(terms.role().id())
                && row.scopeType().equals(terms.scopeType()) && Objects.equals(row.scopeId(), terms.scopeId()))) {
            throw new AccessException(Code.DUPLICATE_GRANT);
        }
    }

    /** An empty group is checked too, or two roles that exclude each other would block everyone who joins later. */
    private void requireGroupCombination(List<GrantRow> held, String roleId) {
        Set<String> together = new LinkedHashSet<>(held.stream().map(GrantRow::roleId).toList());
        together.add(roleId);
        rules.requireCombination(together);
    }

    private void record(AccessCaller caller, String action, GrantView before, GrantView after, List<String> reached,
            String reason) {
        GrantView subject = after == null ? before : after;
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("principalType", subject.principalType().name());
        details.put("principalId", subject.principalId());
        details.put("roleId", subject.roleId());
        details.put("roleLabel", subject.roleLabel());
        details.put("before", state(before));
        details.put("after", state(after));
        details.put("affectedUsers", reached.size());
        if (reason != null) details.put("reason", reason);
        log.record(caller, action, "ACCESS_GRANT", subject.id(), details, reached, subject.roleId());
    }

    private static Map<String, Object> state(GrantView grant) {
        if (grant == null) return Map.of();
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("scopeType", grant.scopeType());
        state.put("scopeId", grant.scopeId() == null ? "" : grant.scopeId());
        state.put("scopeLabel", grant.scopeLabel());
        state.put("expiresAt", grant.expiresAt() == null ? "" : grant.expiresAt().toString());
        if (grant.reason() != null) state.put("reason", grant.reason());
        return state;
    }

    private AccessRole role(String tenantId, String roleId) {
        return accessRoles.find(tenantId, roleId).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vai trò"));
    }

    private GrantRow row(String tenantId, String id) {
        return store.grant(tenantId, id).orElseThrow(GrantAdminService::missing);
    }

    private UserRoleAssignment assignment(String tenantId, String id) {
        return assignments.findById(id).filter(row -> tenantId.equals(row.getTenantId())).orElseThrow(GrantAdminService::missing);
    }

    private User person(String tenantId, String userId) {
        return users.findByIdAndTenantId(userId, tenantId).filter(user -> !"DELETED".equalsIgnoreCase(user.getStatus()))
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));
    }

    private List<User> groupPeople(String tenantId, String groupId) {
        groupRows.findByIdAndTenantIdAndDeletedAtIsNull(groupId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy nhóm"));
        return groups.people(tenantId, groupId);
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Không tìm thấy quyền đã cấp");
    }

    private static List<String> ids(List<User> people) {
        return people.stream().map(User::getId).toList();
    }

    private static String upper(String value) {
        return blank(value) ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
