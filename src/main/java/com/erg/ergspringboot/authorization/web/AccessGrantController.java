package com.erg.ergspringboot.authorization.web;

import com.erg.ergspringboot.authorization.authorization.RbacRoleAssign;
import com.erg.ergspringboot.authorization.authorization.RbacRoleRead;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GrantView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.PageView;
import com.erg.ergspringboot.authorization.internal.access.GrantAdminService;
import com.erg.ergspringboot.authorization.internal.access.GrantAdminService.GrantQuery;
import com.erg.ergspringboot.authorization.internal.access.GrantAdminService.NewGrant;
import com.erg.ergspringboot.authorization.web.AccessRequests.CreateGrantRequest;
import com.erg.ergspringboot.authorization.web.AccessRequests.UpdateGrantRequest;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Access console: who was given which role, where and until when. */
@RestController
@RequestMapping("/api/v1/iam/grants")
public class AccessGrantController {

    private final GrantAdminService grants;

    public AccessGrantController(GrantAdminService grants) {
        this.grants = grants;
    }

    @GetMapping
    @RbacRoleRead
    public ApiResponse<PageView<GrantView>> grants(@RequestParam(required = false) String principalType,
            @RequestParam(required = false) String principalId, @RequestParam(required = false) String roleId,
            @RequestParam(required = false) String status, @RequestParam(required = false) Integer expiringWithinDays,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, HttpServletRequest request) {
        return AccessHttp.ok(grants.page(AccessHttp.caller(request).tenantId(),
                new GrantQuery(principalType, principalId, roleId, status, expiringWithinDays),
                AccessHttp.page(page), AccessHttp.size(size)), request);
    }

    @PostMapping
    @RbacRoleAssign
    public ResponseEntity<ApiResponse<GrantView>> grant(@Valid @RequestBody CreateGrantRequest body, HttpServletRequest request) {
        NewGrant grant = new NewGrant(body.principalType(), body.principalId().trim(), body.roleId().trim(), body.scopeType(),
                body.scopeId(), body.expiresAt(), body.reason(), Boolean.TRUE.equals(body.confirmExternalWrite()));
        return AccessHttp.created(grants.grant(AccessHttp.caller(request), grant), request);
    }

    @PatchMapping("/{grantId}")
    @RbacRoleAssign
    public ApiResponse<GrantView> changeExpiry(@PathVariable String grantId, @RequestBody UpdateGrantRequest body,
            HttpServletRequest request) {
        return AccessHttp.ok(grants.changeExpiry(AccessHttp.caller(request), grantId, body.expiresAt()), request);
    }

    @DeleteMapping("/{grantId}")
    @RbacRoleAssign
    public ResponseEntity<Void> revoke(@PathVariable String grantId, @RequestParam(required = false) String reason,
            HttpServletRequest request) {
        grants.revoke(AccessHttp.caller(request), grantId, reason);
        return ResponseEntity.noContent().build();
    }
}
