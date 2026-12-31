package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.audit.AuditOperations;
import com.erg.ergspringboot.audit.AuditOperations.DayCount;
import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.catalog.BusinessRoleCatalog;
import com.erg.ergspringboot.authorization.catalog.PermissionCatalog;
import com.erg.ergspringboot.authorization.catalog.PermissionUmbrellas;
import com.erg.ergspringboot.authorization.catalog.Product;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog;
import com.erg.ergspringboot.authorization.internal.access.AccessException.Code;
import com.erg.ergspringboot.authorization.internal.access.AccessReadStore.GrantFilter;
import com.erg.ergspringboot.authorization.internal.access.AccessReadStore.MemberFilter;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.AccessMatrix;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ActivityDay;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ExplainReason;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ExplainView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantCounts;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.HolderCount;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MatrixCell;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MatrixProduct;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MatrixRole;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.OverviewView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ReviewItem;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.RoleCounts;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.Severity;
import com.erg.ergspringboot.authorization.persistence.IamGroupRepository;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.platform.security.ExternalAccounts;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Questions about access as it stands: why a person may do a thing, and what the tenant should look at. */
@Service
public class AccessInsight {

    private static final int ACTIVITY_DAYS = 14;
    private static final int EXPIRY_DAYS = 30;
    private static final int DORMANT_DAYS = 90;
    private static final int MANY_ADMINS = 3;
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    private final AccessReadStore store;
    private final AccessRoles roles;
    private final AccessGrants grants;
    private final AccessScopes scopes;
    private final IamGroupRepository groups;
    private final AuditOperations audit;

    AccessInsight(AccessReadStore store, AccessRoles roles, AccessGrants grants, AccessScopes scopes, IamGroupRepository groups,
            AuditOperations audit) {
        this.store = store;
        this.roles = roles;
        this.grants = grants;
        this.scopes = scopes;
        this.groups = groups;
        this.audit = audit;
    }

    /** {@code action} is a switch reference and wins over {@code permission}, one permission name. */
    @Transactional(readOnly = true)
    public ExplainView explain(String tenantId, String userId, String action, String permission, String scopeType, String scopeId) {
        List<String> needed = needed(action, permission);
        if (store.people(tenantId, List.of(userId)).isEmpty()) throw new ResourceNotFoundException("Không tìm thấy tài khoản");
        String type = blank(scopeType) ? AccessScopes.TENANT : scopeType.trim().toUpperCase(Locale.ROOT);
        if (!AccessScopes.TYPES.contains(type)) throw new AccessException(Code.SCOPE_TYPE_INVALID);
        boolean anywhere = AccessScopes.TENANT.equals(type) || blank(scopeId);
        Set<String> places = anywhere ? Set.of() : new TreeSet<>(scopes.selfAndAncestors(tenantId, type, scopeId.trim()));
        if (!anywhere) places.add(scopeId.trim());
        Map<String, AccessRole> byId = roles.byId(tenantId);
        Set<String> open = new TreeSet<>(needed);
        List<ExplainReason> reasons = new ArrayList<>();
        for (GrantView grant : grants.ofPeople(tenantId, List.of(userId)).get(userId)) {
            AccessRole role = byId.get(grant.roleId());
            if (role == null || !anywhere && grant.scopeId() != null && !places.contains(grant.scopeId())) continue;
            List<String> given = needed.stream().filter(name -> PermissionUmbrellas.holds(role.permissions(), name)).toList();
            if (given.isEmpty()) continue;
            given.forEach(open::remove);
            reasons.add(new ExplainReason(grant.id(), grant.roleLabel(), grant.scopeLabel(), grant.source(), grant.viaGroupName()));
        }
        return new ExplainView(open.isEmpty(), reasons, List.copyOf(open));
    }

    private static List<String> needed(String action, String permission) {
        if (!blank(action)) {
            ResourceCatalog.ActionDef found = ResourceCatalog.actionsByRef().get(action.trim());
            if (found == null) throw new AccessException(Code.UNKNOWN_ACTION);
            return found.permissions();
        }
        if (blank(permission) || PermissionCatalog.kindOf(permission.trim()).isEmpty()) {
            throw new AccessException(Code.UNKNOWN_ACTION);
        }
        return List.of(permission.trim());
    }

    /** {@code withActivity}: the caller may read the audit log, where the daily figures come from. */
    @Transactional(readOnly = true)
    public OverviewView overview(String tenantId, boolean withActivity) {
        List<AccessRole> all = roles.list(tenantId);
        Map<String, Integer> holders = store.holders(tenantId);
        List<ActivityDay> activity = withActivity ? activity(tenantId) : List.of();
        int expiring = count(tenantId, null, EXPIRY_DAYS);
        GrantCounts grantCounts = new GrantCounts(
                count(tenantId, null, null) - count(tenantId, BusinessRoleCatalog.STUDENT, null),
                count(tenantId, null, 365 * 100), expiring);
        return new OverviewView(
                (int) store.countMembers(tenantId, MemberFilter.EVERYONE, ExternalAccounts.internalTypes()),
                groups.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId).size(),
                new RoleCounts(all.size(), ofKind(all, AccessRole.Kind.LOCKED), ofKind(all, AccessRole.Kind.BUILT_IN),
                        ofKind(all, AccessRole.Kind.CUSTOM)),
                grantCounts, withActivity ? activity.stream().mapToLong(ActivityDay::denied).sum() : null,
                all.stream().map(role -> new HolderCount(role.id(), role.label(), holders.getOrDefault(role.id(), 0)))
                        .sorted((a, b) -> Integer.compare(b.count(), a.count())).toList(),
                activity, matrix(all), review(tenantId, all, holders, expiring));
    }

    private List<ActivityDay> activity(String tenantId) {
        LocalDate today = LocalDate.now(VIETNAM);
        LocalDate first = today.minusDays(ACTIVITY_DAYS - 1L);
        Map<LocalDate, DayCount> counted = audit.dailyCounts(tenantId, first).stream()
                .collect(Collectors.toMap(DayCount::day, Function.identity()));
        return first.datesUntil(today.plusDays(1)).map(day -> {
            DayCount count = counted.get(day);
            return new ActivityDay(day, count == null ? 0 : count.events(), count == null ? 0 : count.denied());
        }).toList();
    }

    /** Active grants: of one role when given, ending within the days when given. */
    private int count(String tenantId, String roleId, Integer endingWithinDays) {
        return (int) store.countGrants(tenantId, new GrantFilter(null, null, null, roleId, "ACTIVE", endingWithinDays));
    }

    private static int ofKind(List<AccessRole> all, AccessRole.Kind kind) {
        return (int) all.stream().filter(role -> role.kind() == kind).count();
    }

    private static AccessMatrix matrix(List<AccessRole> all) {
        List<MatrixProduct> products = Arrays.stream(Product.values())
                .map(product -> new MatrixProduct(product.name(), product.label())).toList();
        return new AccessMatrix(products, all.stream().map(role -> new MatrixRole(role.id(), role.label(),
                Arrays.stream(Product.values()).map(product -> {
                    int[] cell = AccessMembers.cell(product, role.permissions());
                    return new MatrixCell(cell[0], cell[1]);
                }).toList())).toList());
    }

    private List<ReviewItem> review(String tenantId, List<AccessRole> all, Map<String, Integer> holders, int expiring) {
        List<ReviewItem> items = new ArrayList<>();
        if (expiring > 0) {
            items.add(new ReviewItem("GRANTS_EXPIRING", Severity.WARN, "Quyền sắp hết hạn",
                    "Hết hạn trong " + EXPIRY_DAYS + " ngày tới; gia hạn nếu vẫn cần", expiring));
        }
        int dormant = (int) store.countMembers(tenantId, MemberFilter.dormantFor(DORMANT_DAYS), ExternalAccounts.internalTypes());
        if (dormant > 0) {
            items.add(new ReviewItem("DORMANT_WITH_ACCESS", Severity.RISK, "Lâu không đăng nhập mà vẫn còn quyền",
                    "Không đăng nhập " + DORMANT_DAYS + " ngày; nên thu hồi quyền hoặc khoá tài khoản", dormant));
        }
        int admins = holders.getOrDefault(BusinessRoleCatalog.SUPER_ADMIN, 0);
        items.add(new ReviewItem("ADMIN_HOLDERS", admins > MANY_ADMINS ? Severity.WARN : Severity.INFO, "Người giữ Admin hệ thống",
                "Làm được mọi việc; càng ít người càng an toàn", admins));
        int adjusted = (int) all.stream().filter(role -> role.adjusted() > 0).count();
        if (adjusted > 0) {
            items.add(new ReviewItem("ROLES_ADJUSTED", Severity.INFO, "Vai trò có sẵn đã đổi công tắc",
                    "Khác mặc định; khôi phục được trong trang vai trò", adjusted));
        }
        int unused = (int) all.stream().filter(role -> holders.getOrDefault(role.id(), 0) == 0).count();
        if (unused > 0) {
            items.add(new ReviewItem("ROLES_UNUSED", Severity.INFO, "Vai trò chưa ai giữ",
                    "Vai trò tự tạo không dùng thì nên xoá", unused));
        }
        return items;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
