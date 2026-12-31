package com.erg.ergspringboot.authorization.web;

import com.erg.ergspringboot.authorization.authorization.RbacRoleManage;
import com.erg.ergspringboot.authorization.authorization.RbacRoleRead;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.CatalogView;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleDetail;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleSummary;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.RolePreview;
import com.erg.ergspringboot.authorization.internal.access.RoleAdminService;
import com.erg.ergspringboot.authorization.internal.access.RoleAdminService.RoleDraft;
import com.erg.ergspringboot.authorization.web.AccessRequests.CreateRoleRequest;
import com.erg.ergspringboot.authorization.web.AccessRequests.PreviewRoleRequest;
import com.erg.ergspringboot.authorization.web.AccessRequests.UpdateRoleRequest;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The access console («Quản lý truy cập»): the switch catalog, and every role as a set of switches. */
@RestController
@RequestMapping("/api/v1/iam")
public class AccessCatalogController {

    private final RoleAdminService roles;

    public AccessCatalogController(RoleAdminService roles) {
        this.roles = roles;
    }

    @GetMapping("/catalog")
    @RbacRoleRead
    public ApiResponse<CatalogView> catalog(HttpServletRequest request) {
        return AccessHttp.ok(AccessCatalogViews.catalog(), request);
    }

    @GetMapping("/roles")
    @RbacRoleRead
    public ApiResponse<List<RoleSummary>> roles(@RequestParam(required = false) String kind,
            @RequestParam(required = false) String query, HttpServletRequest request) {
        return AccessHttp.ok(roles.list(AccessHttp.caller(request).tenantId(), kind, query), request);
    }

    @GetMapping("/roles/{roleId}")
    @RbacRoleRead
    public ApiResponse<RoleDetail> role(@PathVariable String roleId, HttpServletRequest request) {
        return AccessHttp.ok(roles.get(AccessHttp.caller(request).tenantId(), roleId), request);
    }

    @PostMapping("/roles")
    @RbacRoleManage
    public ResponseEntity<ApiResponse<RoleDetail>> createRole(@Valid @RequestBody CreateRoleRequest body,
            HttpServletRequest request) {
        RoleDraft draft = new RoleDraft(body.label(), body.description(), body.basedOn(), body.scopeTypes(), body.actions());
        return AccessHttp.created(roles.create(AccessHttp.caller(request), draft), request);
    }

    @PutMapping("/roles/{roleId}")
    @RbacRoleManage
    public ApiResponse<RoleDetail> updateRole(@PathVariable String roleId, @Valid @RequestBody UpdateRoleRequest body,
            HttpServletRequest request) {
        RoleDraft draft = new RoleDraft(body.label(), body.description(), null, body.scopeTypes(), body.actions());
        return AccessHttp.ok(roles.update(AccessHttp.caller(request), roleId, draft, body.version()), request);
    }

    @PostMapping("/roles/{roleId}/restore-default")
    @RbacRoleManage
    public ApiResponse<RoleDetail> restoreRole(@PathVariable String roleId, HttpServletRequest request) {
        return AccessHttp.ok(roles.restoreDefault(AccessHttp.caller(request), roleId), request);
    }

    /** Computes only; nothing is written. */
    @PostMapping("/roles/{roleId}/preview")
    @RbacRoleManage
    public ApiResponse<RolePreview> previewRole(@PathVariable String roleId, @Valid @RequestBody PreviewRoleRequest body,
            HttpServletRequest request) {
        return AccessHttp.ok(roles.preview(AccessHttp.caller(request).tenantId(), roleId, body.actions()), request);
    }

    @DeleteMapping("/roles/{roleId}")
    @RbacRoleManage
    public ResponseEntity<Void> deleteRole(@PathVariable String roleId, HttpServletRequest request) {
        roles.delete(AccessHttp.caller(request), roleId);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
