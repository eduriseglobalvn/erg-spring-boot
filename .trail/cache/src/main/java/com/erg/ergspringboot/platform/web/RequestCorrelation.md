# src/main/java/com/erg/ergspringboot/platform/web/RequestCorrelation.java

- RequestCorrelation · class · L12-L88 — public final class RequestCorrelation
- RequestCorrelation · method · L21-L22 — private RequestCorrelation()
- current · method · L24-L30 — public static String current(HttpServletRequest request)
- getOrCreate · method · L32-L39 — public static String getOrCreate(HttpServletRequest request)
- bind · method · L41-L45 — public static void bind(HttpServletRequest request, String requestId)
- exposeAsHeader · method · L47-L49 — public static HttpServletRequest exposeAsHeader(HttpServletRequest request, String requestId)
- text · method · L51-L57 — private static String text(Object value)
- RequestIdHeaderRequest · class · L59-L87 — private static final class RequestIdHeaderRequest extends HttpServletRequestWrapper
- RequestIdHeaderRequest · method · L62-L65 — private RequestIdHeaderRequest(HttpServletRequest request, String requestId)
- getHeader · method · L67-L70 — @Override public String getHeader(String name)
- getHeaders · method · L72-L77 — @Override public Enumeration<String> getHeaders(String name)
- getHeaderNames · method · L79-L86 — @Override public Enumeration<String> getHeaderNames()
