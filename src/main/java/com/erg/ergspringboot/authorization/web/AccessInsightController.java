package com.erg.ergspringboot.authorization.web;

import com.erg.ergspringboot.authorization.authorization.RbacRoleRead;
import com.erg.ergspringboot.authorization.internal.access.AccessCaller;
import com.erg.ergspringboot.authorization.internal.access.AccessInsight;
import com.erg.ergspringboot.authorization.internal.access.AccessMembers;
import com.erg.ergspringboot.authorization.internal.access.AccessMembers.MemberQuery;
import com.erg.ergspringboot.authorization.internal.access.AccessScopes;
import com.erg.ergspringboot.authorization.internal.access.AccessScreens;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ExplainView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MemberDetail;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MemberView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MyAccess;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.OverviewView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.PageView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ScopeOption;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ScreenView;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Access console, read side: overview, people, screens, places, and why someone may do something. */
@RestController
@RequestMapping("/api/v1/iam")
public class AccessInsightController {

    private final AccessInsight insight;
    private final AccessMembers members;
    private final AccessScreens screens;
    private final AccessScopes scopes;

    public AccessInsightController(AccessInsight insight, AccessMembers members, AccessScreens screens, AccessScopes scopes) {
        this.insight = insight;
        this.members = members;
        this.screens = screens;
        this.scopes = scopes;
    }

    @GetMapping("/overview")
    @RbacRoleRead
    public ApiResponse<OverviewView> overview(HttpServletRequest request) {
        AccessCaller caller = AccessHttp.caller(request);
        return AccessHttp.ok(insight.overview(caller.tenantId(), caller.holds("audit.read")), request);
    }

    /** {@code dormantDays}: only accounts that hold a grant and have not signed in for that many days. */
    @GetMapping("/members")
    @RbacRoleRead
    public ApiResponse<PageView<MemberView>> members(@RequestParam(required = false) String query,
            @RequestParam(required = false) String roleId, @RequestParam(required = false) String scopeType,
            @RequestParam(required = false) String scopeId, @RequestParam(required = false) Boolean external,
            @RequestParam(required = false) Integer dormantDays,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, HttpServletRequest request) {
        return AccessHttp.ok(members.page(AccessHttp.caller(request).tenantId(),
                new MemberQuery(query, roleId, scopeType, scopeId, external, AccessHttp.days(dormantDays)),
                AccessHttp.page(page), AccessHttp.size(size)), request);
    }

    @GetMapping("/members/{userId}")
    @RbacRoleRead
    public ApiResponse<MemberDetail> member(@PathVariable String userId, HttpServletRequest request) {
        return AccessHttp.ok(members.get(AccessHttp.caller(request).tenantId(), userId), request);
    }

    @GetMapping("/scopes")
    @RbacRoleRead
    public ApiResponse<List<ScopeOption>> scopes(@RequestParam String type, @RequestParam(required = false) String query,
            @RequestParam(required = false) String parentId, HttpServletRequest request) {
        return AccessHttp.ok(scopes.search(AccessHttp.caller(request).tenantId(), type, query, parentId), request);
    }

    @GetMapping("/screens")
    @RbacRoleRead
    public ApiResponse<List<ScreenView>> screens(HttpServletRequest request) {
        return AccessHttp.ok(screens.all(AccessHttp.caller(request).tenantId()), request);
    }

    @GetMapping("/explain")
    @RbacRoleRead
    public ApiResponse<ExplainView> explain(@RequestParam String userId, @RequestParam(required = false) String action,
            @RequestParam(required = false) String permission, @RequestParam(required = false) String scopeType,
            @RequestParam(required = false) String scopeId, HttpServletRequest request) {
        return AccessHttp.ok(insight.explain(AccessHttp.caller(request).tenantId(), userId, action, permission, scopeType, scopeId),
                request);
    }

    /** The signed-in person's own reach; every portal reads it to hide screens, buttons and charts. */
    @GetMapping("/me/access")
    public ApiResponse<MyAccess> myAccess(HttpServletRequest request) {
        return AccessHttp.ok(screens.mine(AccessHttp.caller(request).principal().permissions()), request);
    }
}
