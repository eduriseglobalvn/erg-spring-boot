# src/main/java/com/erg/ergspringboot/crm/persistence/CrmReferral.java

- CrmReferral · class · L14-L54 — @Entity @Table( name = "crm_referrals", indexes = { @Index(name = "idx_crm_referrals_school", columnList = "school_id"), @Index(name = "idx_crm_referrals_user", columnList = "referrer_user_id") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class CrmReferral extends BaseEntity
