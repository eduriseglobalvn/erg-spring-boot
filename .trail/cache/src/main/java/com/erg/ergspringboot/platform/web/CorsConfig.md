# src/main/java/com/erg/ergspringboot/platform/web/CorsConfig.java

- CorsConfig · class · L14-L192 — @Configuration public class CorsConfig implements WebMvcConfigurer
- CorsConfig · method · L62-L75 — @Autowired public CorsConfig( Environment environment, ErgHttpProperties httpProperties, com.erg.ergspringboot.platform.security.ErgAuthProperties authProperties)
- CorsConfig · method · L78-L89 — public CorsConfig( Environment environment, String allowedOrigins, String allowedMethods, String allowedHeaders, String exposedHeaders, boolean allowCredentials, long maxAge )
- CorsConfig · method · L91-L117 — public CorsConfig( Environment environment, String allowedOrigins, String allowedMethods, String allowedHeaders, String exposedHeaders, boolean allowCredentials, long maxAge, boolean bffEnabled )
- stripBffForbiddenHeaders · method · L119-L131 — private String stripBffForbiddenHeaders(String value)
- allowedHeadersForTest · method · L133-L135 — String[] allowedHeadersForTest()
- rejectWildcardWithCredentials · method · L139-L150 — private static void rejectWildcardWithCredentials(String[] origins, boolean allowCredentials)
- rejectPlaintextOriginsWithCredentials · method · L155-L167 — private static void rejectPlaintextOriginsWithCredentials( String[] origins, boolean allowCredentials, boolean productionProfile)
- addCorsMappings · method · L169-L178 — @Override public void addCorsMappings(CorsRegistry registry)
- csv · method · L180-L185 — private String[] csv(String value)
- mergeCsv · method · L187-L191 — private String[] mergeCsv(String value, String[] requiredValues)
