package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.catalog.BusinessRoleCatalog;
import com.erg.ergspringboot.authorization.internal.access.AccessException.Code;
import com.erg.ergspringboot.authorization.internal.access.AccessRules.Terms;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GroupDetail;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GroupMember;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GroupSummary;
import com.erg.ergspringboot.authorization.persistence.IamGroup;
import com.erg.ergspringboot.authorization.persistence.IamGroupGrant;
import com.erg.ergspringboot.authorization.persistence.IamGroupGrantRepository;
import com.erg.ergspringboot.authorization.persistence.IamGroupMember;
import com.erg.ergspringboot.authorization.persistence.IamGroupMemberRepository;
import com.erg.ergspringboot.authorization.persistence.IamGroupRepository;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.platform.security.AccountActionGuard;
import com.erg.ergspringboot.platform.security.ExternalAccounts;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Groups of people who receive grants together. Joining a group is receiving its grants, so the same rules apply. */
@Service
public class GroupAdminService {

    private final IamGroupRepository groups;
    private final IamGroupMemberRepository members;
    private final IamGroupGrantRepository groupGrants;
    private final UserRepository users;
    private final AccessGrants grants;
    private final AccessRoles roles;
    private final AccessRules rules;
    private final AccessGroups access;
    private final AccessWriteLog log;
    private final AccountActionGuard guard;

    GroupAdminService(IamGroupRepository groups, IamGroupMemberRepository members, IamGroupGrantRepository groupGrants,
            UserRepository users, AccessGrants grants, AccessRoles roles, AccessRules rules, AccessGroups access,
            AccessWriteLog log, AccountActionGuard guard) {
        this.groups = groups;
        this.members = members;
        this.groupGrants = groupGrants;
        this.users = users;
        this.grants = grants;
        this.roles = roles;
        this.rules = rules;
        this.access = access;
        this.log = log;
        this.guard = guard;
    }

    @Transactional(readOnly = true)
    public List<GroupSummary> list(String tenantId) {
        List<IamGroup> rows = groups.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        Map<String, List<GrantView>> held = grants.ofGroups(tenantId, rows.stream().map(IamGroup::getId).toList());
        return rows.stream().map(group -> new GroupSummary(group.getId(), group.getName(), group.getDescription(),
                access.people(tenantId, group.getId()).size(), held.getOrDefault(group.getId(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public GroupDetail get(String tenantId, String groupId) {
        return detail(tenantId, require(tenantId, groupId));
    }

    @Transactional
    public GroupDetail create(AccessCaller caller, String name, String description) {
        log.lock(caller.tenantId());
        requireFreeName(caller.tenantId(), name.trim());
        IamGroup group = new IamGroup();
        group.setTenantId(caller.tenantId());
        group.setName(name.trim());
        group.setDescription(blankToNull(description));
        group.setCreatedBy(caller.userId());
        group.setUpdatedBy(caller.userId());
        groups.saveAndFlush(group);
        record(caller, "ACCESS_GROUP_CREATED", group, Map.of(), state(group), List.of());
        return detail(caller.tenantId(), group);
    }

    @Transactional
    public GroupDetail update(AccessCaller caller, String groupId, String name, String description) {
        log.lock(caller.tenantId());
        IamGroup group = require(caller.tenantId(), groupId);
        // A group's name is how people recognise what they are joining: only someone who could hand out its roles renames it.
        for (IamGroupGrant grant : groupGrants.findActive(caller.tenantId(), List.of(groupId), OffsetDateTime.now())) {
            caller.requireCovers(role(caller.tenantId(), grant.getRoleId()).permissions());
            rules.requireScopeWithinCaller(caller, grant.getScopeType(), grant.getScopeId());
        }
        Map<String, Object> before = state(group);
        if (!group.getName().equalsIgnoreCase(name.trim())) requireFreeName(caller.tenantId(), name.trim());
        group.setName(name.trim());
        group.setDescription(blankToNull(description));
        group.setUpdatedBy(caller.userId());
        groups.saveAndFlush(group);
        record(caller, "ACCESS_GROUP_UPDATED", group, before, state(group), List.of());
        return detail(caller.tenantId(), group);
    }

    @Transactional
    public void delete(AccessCaller caller, String groupId) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        IamGroup group = require(tenantId, groupId);
        List<IamGroupGrant> held = groupGrants.findByTenantIdAndGroupIdAndRevokedAtIsNull(tenantId, groupId);
        List<User> people = access.people(tenantId, groupId);
        requireMayRemove(caller, held, people, groupId, null);
        Map<String, Object> before = state(group);
        before.put("roles", held.stream().map(IamGroupGrant::getRoleId).toList());
        before.put("members", people.size());
        held.forEach(grant -> access.revoke(caller, grant, "group deleted"));
        group.setDeletedAt(OffsetDateTime.now());
        group.setDeletedBy(caller.userId());
        groups.saveAndFlush(group);
        record(caller, "ACCESS_GROUP_DELETED", group, before, Map.of(), held.isEmpty() ? List.of() : ids(people));
    }

    @Transactional
    public GroupDetail addMembers(AccessCaller caller, String groupId, Collection<String> userIds) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        IamGroup group = require(tenantId, groupId);
        Set<String> joining = new LinkedHashSet<>(userIds.stream().map(String::trim).toList());
        members.findByTenantIdAndGroupId(tenantId, groupId).forEach(member -> joining.remove(member.getUserId()));
        List<User> people = joining.isEmpty() ? List.of() : users.findWithAuthorityByTenantIdAndIdIn(tenantId, joining).stream()
                .filter(user -> !"DELETED".equalsIgnoreCase(user.getStatus())).toList();
        if (people.size() != joining.size()) throw new ResourceNotFoundException("Không tìm thấy tài khoản");
        if (people.isEmpty()) return detail(tenantId, group);
        List<IamGroupGrant> held = groupGrants.findActive(tenantId, List.of(groupId), OffsetDateTime.now());
        for (IamGroupGrant grant : held) {
            Terms terms = new Terms(role(tenantId, grant.getRoleId()), grant.getScopeType(), grant.getScopeId(), grant.getExpiresAt());
            caller.requireCovers(terms.role().permissions());
            rules.requireScopeWithinCaller(caller, terms.scopeType(), terms.scopeId());
            rules.checkPeople(caller, terms, people, false);
        }
        for (User person : people) {
            Set<String> after = new LinkedHashSet<>(guard.currentRoleIds(caller.principal(), person.getId()));
            held.forEach(grant -> after.add(grant.getRoleId()));
            rules.requireCombination(after);
            IamGroupMember member = new IamGroupMember();
            member.setTenantId(tenantId);
            member.setGroupId(groupId);
            member.setUserId(person.getId());
            member.setAddedBy(caller.userId());
            members.save(member);
        }
        members.flush();
        record(caller, "ACCESS_GROUP_MEMBERS_ADDED", group, Map.of(), Map.of("memberIds", ids(people)),
                held.isEmpty() ? List.of() : ids(people));
        return detail(tenantId, group);
    }

    @Transactional
    public void removeMember(AccessCaller caller, String groupId, String userId) {
        String tenantId = caller.tenantId();
        log.lock(tenantId);
        IamGroup group = require(tenantId, groupId);
        IamGroupMember member = members.findByTenantIdAndGroupIdAndUserId(tenantId, groupId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Người này không ở trong nhóm"));
        List<IamGroupGrant> held = groupGrants.findActive(tenantId, List.of(groupId), OffsetDateTime.now());
        List<User> person = users.findWithAuthorityByTenantIdAndIdIn(tenantId, List.of(userId));
        requireMayRemove(caller, held, person, groupId, userId);
        members.delete(member);
        members.flush();
        record(caller, "ACCESS_GROUP_MEMBER_REMOVED", group, Map.of("memberIds", List.of(userId)), Map.of(),
                held.isEmpty() ? List.of() : ids(person));
    }

    /** Leaving a group takes its roles away: the same limits as taking back a grant, and an Admin must remain. */
    private void requireMayRemove(AccessCaller caller, List<IamGroupGrant> held, List<User> people, String groupId, String userId) {
        if (held.stream().anyMatch(grant -> BusinessRoleCatalog.SUPER_ADMIN.equals(grant.getRoleId()))) {
            rules.requireAdminLeft(caller.tenantId(), List.of(), groupId, userId);
        }
        if (held.isEmpty()) return;
        for (IamGroupGrant grant : held) {
            caller.requireCovers(role(caller.tenantId(), grant.getRoleId()).permissions());
            rules.requireScopeWithinCaller(caller, grant.getScopeType(), grant.getScopeId());
        }
        for (User person : people) {
            rules.requireNotSelf(caller, person.getId());
            rules.requireMayActOn(caller, person.getId());
        }
    }

    private GroupDetail detail(String tenantId, IamGroup group) {
        List<GroupMember> people = access.people(tenantId, group.getId()).stream()
                .map(user -> new GroupMember(user.getId(), user.getFullName(), user.getEmail(),
                        ExternalAccounts.isExternal(user.getAccountType())))
                .sorted(java.util.Comparator.comparing(person -> person.fullName() == null ? "" : person.fullName())).toList();
        return new GroupDetail(group.getId(), group.getName(), group.getDescription(), people,
                grants.ofGroups(tenantId, List.of(group.getId())).getOrDefault(group.getId(), List.of()));
    }

    private void record(AccessCaller caller, String action, IamGroup group, Map<String, Object> before,
            Map<String, Object> after, List<String> reached) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("groupId", group.getId());
        details.put("groupLabel", group.getName());
        details.put("before", before);
        details.put("after", after);
        details.put("affectedUsers", reached.size());
        log.record(caller, action, "ACCESS_GROUP", group.getId(), details, reached, null);
    }

    private static Map<String, Object> state(IamGroup group) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("label", group.getName());
        state.put("description", group.getDescription() == null ? "" : group.getDescription());
        return state;
    }

    private void requireFreeName(String tenantId, String name) {
        if (groups.existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(tenantId, name)) {
            throw new AccessException(Code.GROUP_NAME_TAKEN);
        }
    }

    private AccessRole role(String tenantId, String roleId) {
        return roles.find(tenantId, roleId).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vai trò"));
    }

    private IamGroup require(String tenantId, String groupId) {
        return groups.findByIdAndTenantIdAndDeletedAtIsNull(groupId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy nhóm"));
    }

    private static List<String> ids(List<User> people) {
        return people.stream().map(User::getId).toList();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
