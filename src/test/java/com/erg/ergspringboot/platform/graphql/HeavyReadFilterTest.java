package com.erg.ergspringboot.platform.graphql;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.platform.concurrency.HeavyReadGate;
import com.erg.ergspringboot.platform.concurrency.HeavyReadProperties;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

class HeavyReadFilterTest {

    private static final String HEAVY = "query A { lms { classWorkspace(input: {}) { id } } }";

    private HeavyReadGate gate;
    private HeavyReadFilter filter;
    private GraphQlGuardFilter graphQl;

    @BeforeEach
    void setUp() {
        HeavyReadProperties properties = new HeavyReadProperties();
        properties.setTotal(1);
        properties.setMaxWait(Duration.ofMillis(10));
        gate = new HeavyReadGate(properties, (MeterRegistry) null);
        filter = new HeavyReadFilter(gate, new ObjectMapper());
        ErgGraphQlProperties limits = new ErgGraphQlProperties();
        graphQl = new GraphQlGuardFilter(new ObjectMapper(), limits, new GraphQlRateLimiter(limits), filter, "/graphql");
        ErgPrincipal principal = Mockito.mock(ErgPrincipal.class);
        Mockito.when(principal.tenantId()).thenReturn("tenant-a");
        Mockito.when(principal.userId()).thenReturn("teacher-1");
        TestingAuthenticationToken token = new TestingAuthenticationToken(principal, null);
        token.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(token);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletResponse get(String method, String path) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest(method, path), response, new MockFilterChain());
        return response;
    }

    private MockHttpServletResponse ask(String query) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/graphql");
        request.setContentType("application/json");
        request.setContent(new ObjectMapper().writeValueAsBytes(java.util.Map.of("operationName", "A", "query", query)));
        MockHttpServletResponse response = new MockHttpServletResponse();
        graphQl.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void whenFullAHeavyReadIsToldToComeBackWhileExamsAndLoginsPass() throws Exception {
        try (HeavyReadGate.Turn held = gate.enter("someone-else")) {
            for (MockHttpServletResponse busy : new MockHttpServletResponse[] {
                    get("GET", "/api/v1/lms/assignments/a1/progress/questions"), get("GET", "/api/v1/audit/export"), ask(HEAVY)}) {
                assertThat(busy.getStatus()).isEqualTo(429);
                assertThat(busy.getHeader("Retry-After")).isEqualTo("2");
                assertThat(busy.getContentAsString()).contains("SERVER_BUSY");
            }
            assertThat(get("POST", "/api/v1/auth/login").getStatus()).isEqualTo(200);
            assertThat(get("POST", "/api/v1/lms/attempts").getStatus()).isEqualTo(200);
            assertThat(get("PATCH", "/api/v1/lms/attempts/t1/draft").getStatus()).isEqualTo(200);
            assertThat(get("POST", "/api/v1/lms/attempts/t1/submit").getStatus()).isEqualTo(200);
            assertThat(get("GET", "/api/v1/lms/students/me/assignments").getStatus()).isEqualTo(200);
            assertThat(ask("query A { elearning { studentDashboard { id } } }").getStatus()).isEqualTo(200);
        }
        assertThat(ask(HEAVY).getStatus()).isEqualTo(200);
        assertThat(ask(HEAVY).getStatus()).as("the turn came back").isEqualTo(200);
    }
}
