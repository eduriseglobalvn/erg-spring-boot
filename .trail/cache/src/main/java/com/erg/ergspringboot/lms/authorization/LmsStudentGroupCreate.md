# src/main/java/com/erg/ergspringboot/lms/authorization/LmsStudentGroupCreate.java

- LmsStudentGroupCreate · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.student_group.create', '*')") public @interface LmsStudentGroupCreate
