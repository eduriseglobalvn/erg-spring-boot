# src/main/java/com/erg/ergspringboot/crm/persistence/CrmSchoolContact.java

- CrmSchoolContact · class · L13-L57 — @Entity @Table( name = "crm_school_contacts", indexes = { @Index(name = "idx_crm_school_contacts_school", columnList = "school_id"), @Index(name = "idx_crm_school_contacts_type", columnList = "school_id, contact_type"), @Index(name = "idx_crm_school_contacts_phone", columnList = "phone") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class CrmSchoolContact extends BaseEntity
