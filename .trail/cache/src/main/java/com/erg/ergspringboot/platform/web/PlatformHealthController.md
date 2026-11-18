# src/main/java/com/erg/ergspringboot/platform/web/PlatformHealthController.java

- PlatformHealthController · class · L21-L144 — @RestController public class PlatformHealthController
- PlatformHealthController · method · L28-L34 — public PlatformHealthController( @Qualifier("postgresDataSource") DataSource postgresDataSource, ObjectProvider<RedisConnectionFactory> redisConnectionFactory )
- health · method · L36-L53 — @GetMapping({"/api/v1/health", "/healthz"}) public ResponseEntity<ApiResponse<Map<String, Object>>> health(HttpServletRequest request)
- ready · method · L55-L74 — @GetMapping({"/api/v1/ready", "/ready"}) public ResponseEntity<ApiResponse<Map<String, Object>>> ready(HttpServletRequest request)
- metrics · method · L76-L86 — @GetMapping(value = "/metrics", produces = MediaType.TEXT_PLAIN_VALUE) public String metrics()
- ok · method · L88-L101 — private ResponseEntity<ApiResponse<Map<String, Object>>> ok(Map<String, Object> data, HttpServletRequest request)
- serviceUnavailable · method · L103-L117 — private ResponseEntity<ApiResponse<Map<String, Object>>> serviceUnavailable( Map<String, Object> data, HttpServletRequest request)
- isDatabaseReady · method · L119-L125 — private boolean isDatabaseReady(DataSource dataSource)
- isRedisReady · method · L127-L138 — private boolean isRedisReady()
- requestId · method · L140-L143 — private String requestId(HttpServletRequest request)
