# src/main/java/com/erg/ergspringboot/service/profiles/ProfileService.java

- ProfileService · class · L18-L157 — @Service public class ProfileService
- ProfileService · method · L24-L27 — public ProfileService(ProfileRepository profileRepository, UserRepository userRepository)
- getProfile · method · L29-L32 — @Transactional(readOnly = true) public ProfileResponse getProfile(String userId)
- getCurrentProfile · method · L34-L37 — @Transactional(readOnly = true) public ProfileResponse getCurrentProfile(String userId)
- createProfile · method · L39-L53 — @Transactional public ProfileResponse createProfile(CreateProfileRequest request)
- updateProfile · method · L55-L62 — @Transactional public ProfileResponse updateProfile(String userId, UpdateProfileRequest request)
- deleteProfile · method · L64-L68 — @Transactional public void deleteProfile(String userId)
- findByUserId · method · L70-L73 — private Profile findByUserId(String userId)
- apply · method · L75-L89 — private void apply(Profile profile, CreateProfileRequest request)
- apply · method · L91-L105 — private void apply(Profile profile, UpdateProfileRequest request)
- toResponse · method · L107-L129 — private ProfileResponse toResponse(Profile profile)
- isCompleted · method · L131-L134 — private boolean isCompleted(Profile profile)
- parseDate · method · L136-L138 — private OffsetDateTime parseDate(String value)
- toKeyValueString · method · L140-L148 — private String toKeyValueString(Map<String, String> value)
- trimToNull · method · L150-L152 — private String trimToNull(String value)
- iso · method · L154-L156 — private String iso(OffsetDateTime value)
