# src/main/java/com/erg/ergspringboot/users/internal/profile/UserProfileUseCase.java

- UserProfileUseCase · class · L27-L156 — @Service public class UserProfileUseCase
- UserProfileUseCase · method · L34-L37 — public UserProfileUseCase(UserRepository userRepository, UserActivityRepository activityRepository)
- update · method · L39-L50 — @Transactional public UserResponse update( String userId, String tenantId, UpdateProfileRequest request, UserAuditContext auditContext )
- completeOnboarding · method · L52-L68 — @Transactional public OnboardingResponse completeOnboarding(String userId, String tenantId, OnboardingRequest request)
- apply · method · L70-L84 — private void apply(User user, UpdateProfileRequest request)
- record · method · L86-L103 — private void record(User target, UserAuditContext audit, String action, String description, Map<String, Object> before, Map<String, Object> after)
- findUser · method · L105-L108 — private User findUser(String userId, String tenantId)
- toResponse · method · L110-L118 — private UserResponse toResponse(User user)
- lifecycle · method · L120-L130 — private AccountLifecycleResponse lifecycle(User user)
- profileAuditState · method · L132-L135 — private Map<String, Object> profileAuditState(User user)
- roles · method · L137-L141 — private List<String> roles(Set<Role> roles)
- maskEmail · method · L143-L146 — private String maskEmail(String email)
- normalizeTenant · method · L148-L150 — private String normalizeTenant(String tenantId)
- trimToNull · method · L152-L152 — private String trimToNull(String value)
- safe · method · L153-L153 — private String safe(String value)
- toIso · method · L154-L154 — private String toIso(OffsetDateTime value)
- isBlank · method · L155-L155 — private boolean isBlank(String value)
