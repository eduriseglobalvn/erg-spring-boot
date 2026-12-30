package com.erg.ergspringboot.platform.graphql;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.common.response.ErrDetail;
import com.erg.ergspringboot.platform.concurrency.HeavyReadGate;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * Sends heavy reads through {@link HeavyReadGate}: the REST ones by path here, the GraphQL ones by field from
 * {@link GraphQlGuardFilter}. Logins, exam start, drafts and hand-ins are on neither list.
 */
@Component
public class HeavyReadFilter extends OncePerRequestFilter {

    static final int RETRY_AFTER_SECONDS = 2;
    static final String BUSY_CODE = "SERVER_BUSY";
    static final String BUSY_MESSAGE = "The server is busy, please try again in a moment.";

    private static final Pattern PATHS = Pattern.compile(
            "/api/v1/(lms/assignments/[^/]+/progress(/questions)?|reports/jobs/assignments/[^/]+/progress|reports/jobs/[^/]+/download|.+/export)");
    private static final Pattern FIELDS = Pattern.compile("\\b(assignmentProgressWorkspace|classWorkspace|classRosters|classScoreBoard"
            + "|classActivity|teacherHomeworkWorkspace|trainingMonitor|lessonReportMatrix|lessonLogReview|lessonLogClassYear"
            + "|schoolOverviews|schoolOperations|assignmentReport|quizQuestionAnalytics)\\b");
    private static final Pattern MUTATION = Pattern.compile("\\bmutation\\b");

    private final HeavyReadGate gate;
    private final ObjectMapper objectMapper;

    public HeavyReadFilter(HeavyReadGate gate, ObjectMapper objectMapper) {
        this.gate = gate;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"GET".equals(request.getMethod()) || !PATHS.matcher(request.getRequestURI()).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!run(request, response, chain)) {
            response.setHeader("Retry-After", String.valueOf(RETRY_AFTER_SECONDS));
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            ApiResponse<Void> body = ApiResponse.failure(429, ErrDetail.of(BUSY_CODE, BUSY_MESSAGE), request.getRequestURI(), null);
            objectMapper.writeValue(response.getWriter(), body);
        }
    }

    static boolean heavy(String query) {
        return FIELDS.matcher(query).find() && !MUTATION.matcher(query).find();
    }

    /** False when no turn came free; nothing was written then. */
    boolean run(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof ErgPrincipal principal)) {
            chain.doFilter(request, response); // refused further on, before it reads anything
            return true;
        }
        HeavyReadGate.Turn turn = gate.enter(principal.tenantId() + "|" + principal.userId());
        if (turn == null) return false;
        try {
            chain.doFilter(request, response);
        } finally {
            if (request.isAsyncStarted()) request.getAsyncContext().addListener(new Release(turn));
            else turn.close();
        }
        return true;
    }

    private record Release(HeavyReadGate.Turn turn) implements AsyncListener {
        @Override
        public void onComplete(AsyncEvent event) {
            turn.close();
        }

        @Override
        public void onTimeout(AsyncEvent event) {
            turn.close();
        }

        @Override
        public void onError(AsyncEvent event) {
            turn.close();
        }

        @Override
        public void onStartAsync(AsyncEvent event) {
            event.getAsyncContext().addListener(this);
        }
    }
}
