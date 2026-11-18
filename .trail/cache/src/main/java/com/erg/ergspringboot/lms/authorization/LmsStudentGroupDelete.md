# src/main/java/com/erg/ergspringboot/lms/authorization/LmsStudentGroupDelete.java

- LmsStudentGroupDelete · interface · L3-L4 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'lms.student_group.delete', '*')") public @interface LmsStudentGroupDelete
