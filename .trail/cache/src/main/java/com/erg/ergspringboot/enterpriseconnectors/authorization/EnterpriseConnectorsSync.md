# src/main/java/com/erg/ergspringboot/enterpriseconnectors/authorization/EnterpriseConnectorsSync.java

- EnterpriseConnectorsSync · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'enterprise.connectors.sync', 'enterprise.connectors.manage', '*')") public @interface EnterpriseConnectorsSync
