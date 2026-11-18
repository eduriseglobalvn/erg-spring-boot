# src/main/java/com/erg/ergspringboot/platform/graphql/GraphQlRequestContext.java

- GraphQlRequestContext · struct · L7-L24 — public record GraphQlRequestContext( ErgPrincipal principal, UserAccessContext access, String userId, String tenantId, String requestedTenantId, String requestedPortal, String requestId, String operationName, boolean authorizationPresent, List<String> roles, List<String> permissions, List<String> deniedPermissions, List<String> portals )
