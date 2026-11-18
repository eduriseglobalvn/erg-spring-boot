# src/main/java/com/erg/ergspringboot/platform/security/OidcPrincipalBridgeFilter.java

- OidcPrincipalBridgeFilter · class · L35-L218 — @Component @ConditionalOnProperty(name = "erg.auth.bff-enabled", havingValue = "true") public class OidcPrincipalBridgeFilter extends OncePerRequestFilter
- OidcPrincipalBridgeFilter · method · L45-L57 — @Autowired public OidcPrincipalBridgeFilter( UserRepository userRepository, ErgAuthProperties authProperties, ObjectProvider<UserRoleAssignmentRepository> roleAssignments, ObjectProvider<OidcIdentityLinkStore> identityLinks )
- setCollaborators · method · L60-L63 — void setCollaborators(UserRoleAssignmentRepository roleAssignments, OidcIdentityLinkStore identityLinks)
- OidcPrincipalBridgeFilter · method · L66-L68 — public OidcPrincipalBridgeFilter(UserRepository userRepository)
- OidcPrincipalBridgeFilter · method · L71-L75 — public OidcPrincipalBridgeFilter(UserRepository userRepository, String configuredTenantId)
- doFilterInternal · method · L77-L112 — @Override @Transactional(readOnly = true) protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException
- resolveTenant · method · L119-L129 — private String resolveTenant(OidcUser oidcUser)
- resolveUser · method · L137-L158 — private User resolveUser(OidcUser oidcUser, String tenantId, String identifier)
- matchesTrustedIdentifier · method · L160-L166 — private boolean matchesTrustedIdentifier(User user, OidcUser oidcUser, String identifier)
- identifier · method · L168-L172 — private String identifier(OidcUser oidcUser)
- verifiedEmail · method · L174-L180 — private String verifiedEmail(OidcUser oidcUser)
- principal · method · L182-L199 — private ErgPrincipal principal(User user, String sessionId)
- managedEducationUnitIds · method · L201-L211 — private List<String> managedEducationUnitIds(User user)
- roleNames · method · L213-L217 — private List<String> roleNames(User user)
