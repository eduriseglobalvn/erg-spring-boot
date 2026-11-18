# src/main/java/com/erg/ergspringboot/common/response/profiles/ProfileResponses.java

- ProfileResponses · class · L6-L36 — public final class ProfileResponses
- ProfileResponses · method · L8-L9 — private ProfileResponses()
- SocialLinksResponse · struct · L11-L12 — public record SocialLinksResponse(Map<String, String> links)
- ProfileResponse · struct · L14-L35 — public record ProfileResponse( String id, @JsonProperty("user_id") String userId, @JsonProperty("full_name") String fullName, String bio, String phone, @JsonProperty("date_of_birth") String dateOfBirth, String gender, String address, String city, String district, SocialLinksResponse socialLinks, @JsonProperty("avatar_url") String avatarUrl, boolean isProfileCompleted, @JsonProperty("teaching_philosophy") String teachingPhilosophy, Map<String, String> specialties, Double rating, @JsonProperty("internal_note") String internalNote, String createdAt, String updatedAt )
