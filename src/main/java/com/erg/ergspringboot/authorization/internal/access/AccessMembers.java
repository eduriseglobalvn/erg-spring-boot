package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.catalog.Product;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog;
import com.erg.ergspringboot.authorization.internal.access.AccessReadStore.MemberFilter;
import com.erg.ergspringboot.authorization.internal.access.AccessReadStore.PersonRow;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MemberDetail;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MemberView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.PageView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ProductAccess;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ScreenRef;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.platform.security.EffectiveGrants;
import com.erg.ergspringboot.platform.security.ExternalAccounts;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Who has access: staff and outside accounts with their grants, and what one person can reach in the end. */
@Service
public class AccessMembers {

    private final AccessReadStore store;
    private final AccessGrants grants;
    private final UserRepository users;
    private final EffectiveGrants effective;

    AccessMembers(AccessReadStore store, AccessGrants grants, UserRepository users, EffectiveGrants effective) {
        this.store = store;
        this.grants = grants;
        this.users = users;
        this.effective = effective;
    }

    public record MemberQuery(String query, String roleId, String scopeType, String scopeId, Boolean external,
                              Integer dormantDays) {
    }

    @Transactional(readOnly = true)
    public PageView<MemberView> page(String tenantId, MemberQuery query, int page, int size) {
        String scopeType = text(query.scopeType());
        MemberFilter filter = new MemberFilter(text(query.query()), text(query.roleId()),
                scopeType == null ? null : scopeType.toUpperCase(Locale.ROOT), text(query.scopeId()), query.external(),
                MemberFilter.since(query.dormantDays()));
        Set<String> internal = ExternalAccounts.internalTypes();
        List<PersonRow> people = store.members(tenantId, filter, internal, page * size, size);
        Map<String, List<GrantView>> held = grants.ofPeople(tenantId, people.stream().map(PersonRow::id).toList());
        return new PageView<>(people.stream().map(person -> new MemberView(person.id(), person.fullName(), person.email(),
                person.accountType(), ExternalAccounts.isExternal(person.accountType()), person.status(),
                person.lastLoginAt(), held.get(person.id()))).toList(), page, size,
                store.countMembers(tenantId, filter, internal));
    }

    @Transactional(readOnly = true)
    public MemberDetail get(String tenantId, String userId) {
        PersonRow person = store.people(tenantId, List.of(userId)).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));
        Set<String> permissions = permissions(tenantId, userId);
        return new MemberDetail(person.id(), person.fullName(), person.email(), person.accountType(),
                ExternalAccounts.isExternal(person.accountType()), person.status(), person.lastLoginAt(),
                grants.ofPeople(tenantId, List.of(userId)).get(userId), products(permissions),
                ScreenCatalog.openTo(permissions).stream()
                        .map(screen -> new ScreenRef(screen.code(), screen.label(), screen.portal().label())).toList());
    }

    /** The same resolution the request principal uses, so the drawer cannot say more or less than the person can do. */
    private Set<String> permissions(String tenantId, String userId) {
        User user = users.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));
        return new TreeSet<>(effective.resolve(user, effective.of(userId, tenantId, OffsetDateTime.now())).granted());
    }

    static List<ProductAccess> products(Set<String> permissions) {
        List<ProductAccess> result = new ArrayList<>();
        for (Product product : Product.values()) {
            int[] cell = cell(product, permissions);
            result.add(new ProductAccess(product.name(), product.label(), cell[0], cell[1]));
        }
        return result;
    }

    /** Switches of a product that are on, and how many it has. */
    static int[] cell(Product product, Set<String> permissions) {
        int[] cell = new int[2];
        ResourceCatalog.of(product).forEach(resource -> resource.actions().forEach(action -> {
            cell[1]++;
            if (AccessRole.on(permissions, action)) cell[0]++;
        }));
        return cell;
    }

    private static String text(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
