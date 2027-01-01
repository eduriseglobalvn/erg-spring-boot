package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.DataClass;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** Response shapes of the access console ({@code /api/v1/iam}); never JPA entities. */
public final class AccessViews {

    private AccessViews() {
    }

    public record PageView<T>(List<T> items, int page, int size, long total) {
    }

    public record SwitchChange(String ref, String label) {
    }

    /** What saving the switches would do; nothing is written. */
    public record RolePreview(List<SwitchChange> added, List<SwitchChange> removed, int affectedUsers,
                              List<String> screensGained, List<String> screensLost) {
    }

    public enum PrincipalType { USER, GROUP }

    public enum GrantStatus { ACTIVE, EXPIRED, REVOKED }

    public enum GrantSource { DIRECT, GROUP }

    public record GrantView(String id, PrincipalType principalType, String principalId, String principalName,
                            String roleId, String roleLabel, String roleKind, String scopeType, String scopeId,
                            String scopeLabel, OffsetDateTime expiresAt, String grantedBy, String grantedByName,
                            OffsetDateTime grantedAt, GrantSource source, String viaGroupId, String viaGroupName,
                            GrantStatus status, String reason) {
    }

    public record MemberView(String userId, String fullName, String email, String accountType, boolean external,
                             String status, OffsetDateTime lastLoginAt, List<GrantView> grants) {
    }

    public record ProductAccess(String code, String label, int enabledActions, int totalActions) {
    }

    public record ScreenRef(String code, String label, String portalLabel) {
    }

    public record MemberDetail(String userId, String fullName, String email, String accountType, boolean external,
                               String status, OffsetDateTime lastLoginAt, List<GrantView> grants,
                               List<ProductAccess> products, List<ScreenRef> screens) {
    }

    public record GroupSummary(String id, String name, String description, int memberCount, List<GrantView> grants) {
    }

    public record GroupMember(String userId, String fullName, String email, boolean external) {
    }

    public record GroupDetail(String id, String name, String description, List<GroupMember> members,
                              List<GrantView> grants) {
    }

    public record ScopeOption(String id, String type, String label, String parentLabel) {
    }

    /** {@code also}: permissions the click needs besides {@code permission}; usually empty. */
    public record ButtonView(String code, String label, String permission, List<String> also, List<String> roles) {
    }

    public record WidgetView(String code, String label, String permission, DataClass dataClass, List<String> roles) {
    }

    /** {@code requires}: one name of each list must be held, {@code open} being the first list; the portal's gate comes on top. */
    public record ScreenView(String portal, String portalLabel, String group, String code, String label, String path,
                             List<String> open, List<List<String>> requires, List<String> roles, List<ButtonView> buttons, List<WidgetView> widgets) {
    }

    /** {@code buttons}: screen code to the buttons the caller may press on it. */
    public record MyAccess(List<String> permissions, List<String> screens, Map<String, List<String>> buttons,
                           List<String> widgets, MyRoutes routes) {
    }

    /**
     * What the portals gate their pages with: a path in {@code known} is open only when {@code allowed} has it; a path
     * that is not in {@code known} is not decided here.
     */
    public record MyRoutes(List<OpenRoute> allowed, List<String> known) {
    }

    public record OpenRoute(String code, String portal, String path) {
    }

    public record ExplainReason(String grantId, String roleLabel, String scopeLabel, GrantSource source,
                                String viaGroupName) {
    }

    public record ExplainView(boolean allowed, List<ExplainReason> reasons, List<String> missing) {
    }

    public record RoleCounts(int total, int locked, int builtIn, int custom) {
    }

    public record GrantCounts(int total, int withExpiry, int expiringIn30Days) {
    }

    public record HolderCount(String roleId, String label, int count) {
    }

    public record ActivityDay(LocalDate date, long actions, long denied) {
    }

    public record MatrixProduct(String code, String label) {
    }

    public record MatrixCell(int enabled, int total) {
    }

    public record MatrixRole(String roleId, String label, List<MatrixCell> cells) {
    }

    public record AccessMatrix(List<MatrixProduct> products, List<MatrixRole> roles) {
    }

    public enum Severity { INFO, WARN, RISK }

    public record ReviewItem(String code, Severity severity, String title, String detail, int count) {
    }

    /** {@code activity} is empty and {@code denied14Days} null for a caller who may not read the audit log. */
    public record OverviewView(int members, int groups, RoleCounts roles, GrantCounts grants, Long denied14Days,
                               List<HolderCount> holders, List<ActivityDay> activity, AccessMatrix matrix,
                               List<ReviewItem> review) {
    }
}
