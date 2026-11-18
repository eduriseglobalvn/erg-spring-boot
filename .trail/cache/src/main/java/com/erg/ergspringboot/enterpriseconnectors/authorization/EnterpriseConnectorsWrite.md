# src/main/java/com/erg/ergspringboot/enterpriseconnectors/authorization/EnterpriseConnectorsWrite.java

- EnterpriseConnectorsWrite · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'enterprise.connectors.manage', '*')") public @interface EnterpriseConnectorsWrite
