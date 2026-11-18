# src/main/java/com/erg/ergspringboot/lms/persistence/StudentGroupMember.java

- StudentGroupMember · class · L15-L41 — @Data @NoArgsConstructor @AllArgsConstructor @Entity @IdClass(StudentGroupMemberId.class) @Table( name = "student_group_members", indexes = { @Index(name = "idx_student_group_members_tenant_student", columnList = "tenant_id, student_id") } ) public class StudentGroupMember
