# src/main/java/com/erg/ergspringboot/common/request/users/UserRequests.java

- UserRequests · class · L11-L118 — public final class UserRequests
- UserRequests · method · L13-L14 — private UserRequests()
- OnboardingRequest · struct · L16-L28 — public record OnboardingRequest( @NotBlank @Size(min = 2, max = 100) String fullName, @Size(max = 20) String phone, @Size(max = 500) String bio, String gender, @JsonProperty("date_of_birth") String dateOfBirth, @Size(max = 255) String address, @Size(max = 100) String city, @Size(max = 100) String district, @JsonProperty("job_title") @Size(max = 100) String jobTitle, @Size(max = 100) String region )
- ChangePasswordRequest · struct · L30-L34 — public record ChangePasswordRequest( @JsonProperty("old_password") @NotBlank String oldPassword, @JsonProperty("new_password") @NotBlank @Size(min = 8, max = 128) String newPassword )
- UpdateProfileRequest · struct · L36-L50 — public record UpdateProfileRequest( @JsonProperty("full_name") @Size(min = 2, max = 100) String fullName, @Size(max = 20) String phone, @Size(max = 500) String bio, String gender, @JsonProperty("date_of_birth") String dateOfBirth, @Size(max = 255) String address, @Size(max = 100) String city, @Size(max = 100) String district, @JsonProperty("job_title") @Size(max = 100) String jobTitle, @Size(max = 100) String region, @JsonProperty("social_links") Map<String, String> socialLinks, @JsonProperty("avatar_url") String avatarUrl )
- AdminUpdateUserStatusRequest · struct · L52-L53 — public record AdminUpdateUserStatusRequest(@NotBlank String status)
- AdminCreateUserRequest · struct · L55-L64 — public record AdminCreateUserRequest( @NotBlank @Email String primaryEmail, @NotBlank @Size(min = 2, max = 100) String fullName, @Size(max = 20) String phone, @Email String recoveryEmail, @NotEmpty List<String> roleGroupIds, @NotEmpty List<AccessPolicyRequest> policies, @NotBlank String credentialDelivery )
- AccessPolicyRequest · struct · L66-L72 — public record AccessPolicyRequest( @NotBlank String scopeType, @NotBlank String scopeId, @NotBlank String roleGroup, @NotEmpty List<String> modules )
- RecoveryEmailChallengeRequest · struct · L74-L75 — public record RecoveryEmailChallengeRequest(@NotBlank @Email String recoveryEmail)
- RecoveryEmailVerifyRequest · struct · L77-L81 — public record RecoveryEmailVerifyRequest( @NotBlank String challengeId, @NotBlank @Size(min = 6, max = 6) String otp )
- CredentialDeliveryRequest · struct · L83-L84 — public record CredentialDeliveryRequest(@NotBlank String credentialDelivery)
- BulkStatusRequest · struct · L86-L90 — public record BulkStatusRequest( @JsonProperty("user_ids") @NotEmpty List<String> userIds, @NotBlank String status )
- BulkDeleteRequest · struct · L92-L95 — public record BulkDeleteRequest( @JsonProperty("user_ids") @NotEmpty List<String> userIds )
- AdminAssignRolesRequest · struct · L97-L100 — public record AdminAssignRolesRequest( @NotEmpty List<String> roles )
- AdminAssignPermissionsRequest · struct · L102-L108 — public record AdminAssignPermissionsRequest( @NotEmpty List<String> permissions, @JsonProperty("grant_type") @NotBlank String grantType, @Size(max = 255) String reason, @JsonProperty("expires_at") String expiresAt )
- ListUsersQuery · struct · L110-L117 — public record ListUsersQuery( Integer page, Integer limit, String search, String status, String role )
