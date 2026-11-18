# src/main/java/com/erg/ergspringboot/lms/authorization/LmsStudentGroupUpdate.java

- LmsStudentGroupUpdate · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.student_group.update', '*')") public @interface LmsStudentGroupUpdate
