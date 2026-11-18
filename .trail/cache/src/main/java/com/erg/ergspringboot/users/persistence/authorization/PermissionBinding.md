# src/main/java/com/erg/ergspringboot/users/persistence/authorization/PermissionBinding.java

- PermissionBinding · class · L17-L49 — @Entity @Table( name = "permission_bindings", indexes = { @Index(name = "idx_permission_bindings_permission", columnList = "permission_id, enforced") } ) @Data @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true) public class PermissionBinding extends BaseEntity
