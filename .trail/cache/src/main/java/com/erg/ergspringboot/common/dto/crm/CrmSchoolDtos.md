# src/main/java/com/erg/ergspringboot/common/dto/crm/CrmSchoolDtos.java

- CrmSchoolDtos · class · L7-L54 — public final class CrmSchoolDtos
- CrmSchoolDtos · method · L9-L10 — private CrmSchoolDtos()
- CrmSchoolListResponse · struct · L12-L13 — public record CrmSchoolListResponse(List<CrmSchoolSummaryResponse> items)
- CrmSchoolSummaryResponse · struct · L15-L24 — public record CrmSchoolSummaryResponse( String schoolId, String schoolName, String status, OffsetDateTime signedAt, BigDecimal signedRevenue, SchoolContactResponse primaryContact, SchoolReferrerResponse introducedBy )
- SchoolContactResponse · struct · L26-L34 — public record SchoolContactResponse( String id, String name, String position, String phone, String email, boolean primary )
- SchoolReferrerResponse · struct · L36-L42 — public record SchoolReferrerResponse( String userId, String name, String phone, String note )
- CrmSchoolPerformanceResponse · struct · L44-L53 — public record CrmSchoolPerformanceResponse( long totalSchools, long signedSchools, long lostSchools, long inProgressSchools, BigDecimal conversionRate, BigDecimal signedRevenue, BigDecimal averageDealValue )
