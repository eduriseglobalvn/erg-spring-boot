# src/main/java/com/erg/ergspringboot/platform/security/TrustedClientIpResolver.java

- TrustedClientIpResolver · class · L12-L71 — @Component public class TrustedClientIpResolver
- TrustedClientIpResolver · method · L16-L19 — @Autowired public TrustedClientIpResolver(com.erg.ergspringboot.platform.web.ErgHttpProperties properties)
- TrustedClientIpResolver · method · L22-L29 — public TrustedClientIpResolver( String trustedProxyCidrs)
- resolve · method · L31-L49 — public String resolve(HttpServletRequest request)
- trusted · method · L51-L53 — private boolean trusted(String address)
- literal · method · L55-L66 — private String literal(String input)
- value · method · L68-L70 — private static String value(String value)
