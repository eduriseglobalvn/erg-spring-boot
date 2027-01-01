package com.erg.ergspringboot.authorization.web;

import com.erg.ergspringboot.authorization.authorization.RbacRoleManage;
import com.erg.ergspringboot.authorization.authorization.RbacRoleRead;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GroupDetail;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.GroupSummary;
import com.erg.ergspringboot.authorization.internal.access.GroupAdminService;
import com.erg.ergspringboot.authorization.web.AccessRequests.AddGroupMembersRequest;
import com.erg.ergspringboot.authorization.web.AccessRequests.GroupRequest;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Access console: groups of people who receive grants together. */
@RestController
@RequestMapping("/api/v1/iam/groups")
public class AccessGroupController {

    private final GroupAdminService groups;

    public AccessGroupController(GroupAdminService groups) {
        this.groups = groups;
    }

    @GetMapping
    @RbacRoleRead
    public ApiResponse<List<GroupSummary>> groups(HttpServletRequest request) {
        return AccessHttp.ok(groups.list(AccessHttp.caller(request).tenantId()), request);
    }

    @GetMapping("/{groupId}")
    @RbacRoleRead
    public ApiResponse<GroupDetail> group(@PathVariable String groupId, HttpServletRequest request) {
        return AccessHttp.ok(groups.get(AccessHttp.caller(request).tenantId(), groupId), request);
    }

    @PostMapping
    @RbacRoleManage
    public ResponseEntity<ApiResponse<GroupDetail>> createGroup(@Valid @RequestBody GroupRequest body, HttpServletRequest request) {
        return AccessHttp.created(groups.create(AccessHttp.caller(request), body.name(), body.description()), request);
    }

    @PutMapping("/{groupId}")
    @RbacRoleManage
    public ApiResponse<GroupDetail> updateGroup(@PathVariable String groupId, @Valid @RequestBody GroupRequest body,
            HttpServletRequest request) {
        return AccessHttp.ok(groups.update(AccessHttp.caller(request), groupId, body.name(), body.description()), request);
    }

    @DeleteMapping("/{groupId}")
    @RbacRoleManage
    public ResponseEntity<Void> deleteGroup(@PathVariable String groupId, HttpServletRequest request) {
        groups.delete(AccessHttp.caller(request), groupId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{groupId}/members")
    @RbacRoleManage
    public ApiResponse<GroupDetail> addMembers(@PathVariable String groupId, @Valid @RequestBody AddGroupMembersRequest body,
            HttpServletRequest request) {
        return AccessHttp.ok(groups.addMembers(AccessHttp.caller(request), groupId, body.userIds()), request);
    }

    @DeleteMapping("/{groupId}/members/{userId}")
    @RbacRoleManage
    public ResponseEntity<Void> removeMember(@PathVariable String groupId, @PathVariable String userId, HttpServletRequest request) {
        groups.removeMember(AccessHttp.caller(request), groupId, userId);
        return ResponseEntity.noContent().build();
    }
}
