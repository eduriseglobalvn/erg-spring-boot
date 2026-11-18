# src/main/java/com/erg/ergspringboot/enterpriseconnectors/authorization/EnterpriseConnectorsRead.java

- EnterpriseConnectorsRead · interface · L10-L15 — @Documented @Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME) @PreAuthorize("@methodAuthorization.isAllowedAny(authentication, 'enterprise.connectors.read', 'enterprise.connectors.manage', '*')") public @interface EnterpriseConnectorsRead
