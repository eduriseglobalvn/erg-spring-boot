package com.erg.ergspringboot.authorization.web;

import com.erg.ergspringboot.authorization.internal.access.AccessViews.PrincipalType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/** Request bodies of the access console; the shape rules live here, the access rules in the services. */
public final class AccessRequests {

    private AccessRequests() {
    }

    public record CreateRoleRequest(@NotBlank @Size(max = 120) String label, @Size(max = 1000) String description,
                                    @Size(max = 36) String basedOn, @NotEmpty List<String> scopeTypes,
                                    @NotNull List<String> actions) {
    }

    public record UpdateRoleRequest(@Size(max = 120) String label, @Size(max = 1000) String description,
                                    List<String> scopeTypes, @NotNull List<String> actions, @NotNull Long version) {
    }

    public record PreviewRoleRequest(@NotNull List<String> actions) {
    }

    public record CreateGrantRequest(@NotNull PrincipalType principalType, @NotBlank @Size(max = 36) String principalId,
                                     @NotBlank @Size(max = 36) String roleId, @NotBlank String scopeType,
                                     @Size(max = 36) String scopeId, OffsetDateTime expiresAt,
                                     @Size(max = 500) String reason, Boolean confirmExternalWrite) {
    }

    /** {@code null} removes the end date. */
    public record UpdateGrantRequest(OffsetDateTime expiresAt) {
    }

    public record GroupRequest(@NotBlank @Size(max = 120) String name, @Size(max = 1000) String description) {
    }

    public record AddGroupMembersRequest(@NotEmpty @Size(max = 100) List<@NotBlank String> userIds) {
    }
}
