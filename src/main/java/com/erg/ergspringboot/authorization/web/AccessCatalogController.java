package com.erg.ergspringboot.authorization.web;

import com.erg.ergspringboot.authorization.authorization.RbacRoleRead;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.CatalogView;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleDetail;
import com.erg.ergspringboot.authorization.catalog.AccessCatalogViews.RoleSummary;
import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read side of the access console ("Quản lý truy cập"): the switch catalog and every role as switches.
 * Nothing here changes data; roles marked PROPOSED exist only in the catalog until they are approved.
 */
@RestController
@RequestMapping("/api/v1/iam")
public class AccessCatalogController {

    @GetMapping("/catalog")
    @RbacRoleRead
    public ApiResponse<CatalogView> catalog(HttpServletRequest request) {
        return ok(AccessCatalogViews.catalog(), request);
    }

    @GetMapping("/roles")
    @RbacRoleRead
    public ApiResponse<List<RoleSummary>> roles(HttpServletRequest request) {
        return ok(AccessCatalogViews.roles(), request);
    }

    @GetMapping("/roles/{roleId}")
    @RbacRoleRead
    public ApiResponse<RoleDetail> role(@PathVariable String roleId, HttpServletRequest request) {
        RoleDetail detail = AccessCatalogViews.role(roleId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vai trò"));
        return ok(detail, request);
    }

    private static <T> ApiResponse<T> ok(T data, HttpServletRequest request) {
        return ApiResponse.success(200, "Success", data, request.getRequestURI(), RequestCorrelation.current(request));
    }
}
