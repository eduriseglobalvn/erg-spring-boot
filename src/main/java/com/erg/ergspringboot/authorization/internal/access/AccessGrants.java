package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.internal.access.AccessReadStore.GrantFilter;
import com.erg.ergspringboot.authorization.internal.access.AccessReadStore.GrantRow;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantSource;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantStatus;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.PageView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.PrincipalType;
import com.erg.ergspringboot.authorization.persistence.IamGroupMember;
import com.erg.ergspringboot.authorization.persistence.IamGroupMemberRepository;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Grants as the console shows them: role and place by name, and through which group a person holds them. */
@Component
class AccessGrants {

    private static final int ALL = 5_000;

    private final AccessReadStore store;
    private final AccessRoles roles;
    private final IamGroupMemberRepository members;

    AccessGrants(AccessReadStore store, AccessRoles roles, IamGroupMemberRepository members) {
        this.store = store;
        this.roles = roles;
        this.members = members;
    }

    @Transactional(readOnly = true)
    public PageView<GrantView> page(String tenantId, GrantFilter filter, int page, int size) {
        Map<String, AccessRole> byId = roles.byId(tenantId);
        List<GrantView> items = store.grants(tenantId, filter, page * size, size).stream().map(row -> view(row, byId)).toList();
        return new PageView<>(items, page, size, store.countGrants(tenantId, filter));
    }

    @Transactional(readOnly = true)
    public GrantView get(String tenantId, String id) {
        return store.grant(tenantId, id).map(row -> view(row, roles.byId(tenantId)))
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy quyền đã cấp"));
    }

    /** Active grants of each person: their own, then those of their groups. Everyone asked for has an entry. */
    @Transactional(readOnly = true)
    public Map<String, List<GrantView>> ofPeople(String tenantId, Collection<String> userIds) {
        Map<String, List<GrantView>> result = new LinkedHashMap<>();
        userIds.forEach(id -> result.put(id, new ArrayList<>()));
        if (userIds.isEmpty()) return result;
        Map<String, AccessRole> byId = roles.byId(tenantId);
        store.grants(tenantId, GrantFilter.ofUsers(userIds), 0, ALL)
                .forEach(row -> result.get(row.principalId()).add(view(row, byId)));
        Map<String, List<GrantView>> byGroup = ofGroups(tenantId,
                members.findByTenantIdAndUserIdIn(tenantId, userIds).stream().map(IamGroupMember::getGroupId).distinct().toList());
        members.findByTenantIdAndUserIdIn(tenantId, userIds)
                .forEach(member -> result.get(member.getUserId()).addAll(byGroup.getOrDefault(member.getGroupId(), List.of())));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, List<GrantView>> ofGroups(String tenantId, Collection<String> groupIds) {
        if (groupIds.isEmpty()) return Map.of();
        Map<String, AccessRole> byId = roles.byId(tenantId);
        return store.grants(tenantId, GrantFilter.ofGroups(groupIds), 0, ALL).stream().map(row -> view(row, byId))
                .collect(Collectors.groupingBy(GrantView::principalId));
    }

    private static GrantView view(GrantRow row, Map<String, AccessRole> roles) {
        AccessRole role = roles.get(row.roleId());
        boolean group = "GROUP".equals(row.principalType());
        return new GrantView(row.id(), PrincipalType.valueOf(row.principalType()), row.principalId(), row.principalName(),
                row.roleId(), role == null ? row.roleName() : role.label(),
                role == null ? AccessRole.Kind.BUILT_IN.name() : role.kind().name(), row.scopeType(), row.scopeId(),
                row.scopeLabel() == null ? (row.scopeId() == null ? AccessScopes.TENANT_LABEL : row.scopeId()) : row.scopeLabel(),
                row.expiresAt(), row.grantedBy(), row.grantedByName(), row.grantedAt(),
                group ? GrantSource.GROUP : GrantSource.DIRECT, group ? row.principalId() : null,
                group ? row.principalName() : null, status(row), row.reason());
    }

    static GrantStatus status(GrantRow row) {
        if (row.revokedAt() != null) return GrantStatus.REVOKED;
        return row.expiresAt() != null && !row.expiresAt().isAfter(OffsetDateTime.now()) ? GrantStatus.EXPIRED : GrantStatus.ACTIVE;
    }
}
