# src/main/java/com/erg/ergspringboot/crm/persistence/CrmSchoolProfile.java

- CrmSchoolProfile · class · L20-L107 — @Entity @Table( name = "crm_school_profiles", indexes = { @Index(name = "idx_crm_school_profiles_school", columnList = "school_id"), @Index(name = "idx_crm_school_profiles_owner", columnList = "owner_user_id"), @Index(name = "idx_crm_school_profiles_referrer", columnList = "introduced_by_user_id") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class CrmSchoolProfile extends BaseEntity
