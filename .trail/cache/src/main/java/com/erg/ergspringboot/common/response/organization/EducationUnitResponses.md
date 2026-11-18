# src/main/java/com/erg/ergspringboot/common/response/organization/EducationUnitResponses.java

- EducationUnitResponses · class · L6-L25 — public final class EducationUnitResponses
- EducationUnitResponses · method · L8-L9 — private EducationUnitResponses()
- EducationUnitResponse · struct · L11-L21 — public record EducationUnitResponse( String id, String name, String slug, String type, @JsonProperty("parent_id") String parentId, @JsonProperty("logo_url") String logoUrl, String description, String status )
- EducationUnitListResponse · struct · L23-L24 — public record EducationUnitListResponse(List<EducationUnitResponse> educationUnits)
