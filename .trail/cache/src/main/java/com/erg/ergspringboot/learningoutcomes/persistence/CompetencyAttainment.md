# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/CompetencyAttainment.java

- CompetencyAttainment · class · L15-L58 — @Entity @Table(name = "competency_attainments", indexes = { @Index(name = "idx_competency_attainments_tenant_learner", columnList = "tenant_id, learner_id, achieved_at"), @Index(name = "idx_competency_attainments_tenant_competency", columnList = "tenant_id, competency_id, status") }) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class CompetencyAttainment extends BaseEntity
