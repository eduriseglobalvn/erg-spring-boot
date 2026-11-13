package com.erg.ergspringboot.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.UnauthorizedException;
import graphql.schema.GraphQLArgument;
import graphql.schema.GraphQLEnumType;
import graphql.schema.GraphQLFieldDefinition;
import graphql.schema.GraphQLInputObjectType;
import graphql.schema.GraphQLInputType;
import graphql.schema.GraphQLList;
import graphql.schema.GraphQLNonNull;
import graphql.schema.GraphQLObjectType;
import graphql.schema.GraphQLOutputType;
import graphql.schema.GraphQLScalarType;
import graphql.schema.GraphQLSchema;
import graphql.schema.GraphQLType;
import graphql.schema.GraphQLTypeUtil;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.graphql.execution.GraphQlSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * STU-03: a learner token may reach only the APIs the student portal calls. Every REST mapping and every
 * GraphQL operation field is called with the live grants of {@code role_lms_student}; anything outside the
 * allowlist must stop at the authorization layer (401/403), so an endpoint that forgets its permission
 * annotation turns this test red.
 */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIf("postgresFixtureAvailable")
class StudentApiAllowlistMatrixTest {

    private static final String STUDENT_ROLE_ID = "role_lms_student";
    private static final String STUDENT_USER_ID = "usr_stu_ba_0001";
    private static final String TENANT = "erg";

    /** REST calls of the student portal in erg-system (method + mapping pattern exactly as declared). */
    static final Set<String> STUDENT_PORTAL_REST = Set.of(
            // src/features/lcms/quiz/quiz-runtime/api (API_ENDPOINTS.lms.*)
            "GET /api/v1/lms/quizzes/{quizId}/package",
            "POST /api/v1/lms/attempts",
            "PATCH /api/v1/lms/attempts/{attemptId}/draft",
            "PUT /api/v1/lms/attempts/{attemptId}/answers/{questionId}",
            "POST /api/v1/lms/attempts/{attemptId}/sync",
            "POST /api/v1/lms/attempts/{attemptId}/submit",
            // src/features/elearning/portable-exam (PortableResultImportCard on /student/portable-exam); the
            // lcms quiz-packages manifest/download/updates helpers there have no caller and need lms.quiz.read.
            "POST /api/v1/lms/attempts/import",
            // learner self reads (STU-03 "students/me")
            "GET /api/v1/lms/students/me/assignments",
            "GET /api/v1/lms/students/me/scores"
    );

    /**
     * Self-service APIs every signed-in account holds through the baseline {@code profile.self} grant or a self
     * permission; each acts on the caller's own record only. STU-04 decides which of them learners keep.
     */
    static final Set<String> SELF_SERVICE_REST = Set.of(
            "GET /api/v1/users/me",
            "PATCH /api/v1/users/me",
            "PUT /api/v1/users/me/password",
            "POST /api/v1/users/me/onboarding",
            "POST /api/v1/users/onboarding",
            "POST /api/v1/users/me/recovery-email/challenges",
            "POST /api/v1/users/me/recovery-email/verify",
            "GET /api/v1/users/me/sessions",
            "DELETE /api/v1/users/me/sessions/{sessionId}",
            "POST /api/v1/auth/logout-all",
            "GET /api/v1/auth/login-attempts",
            "GET /api/v1/auth/security/ip-status",
            "GET /api/v1/profiles/me",
            "GET /api/v1/calendar/my-calendar",
            "PUT /api/v1/notifications/preferences",
            "POST /api/v1/notification-devices",
            "GET /api/v1/notification-devices/web-push-config"
    );

    /** Reviewed by hand: reachable without a permission but harmless for a learner. */
    static final Set<String> REVIEWED_REST = Set.of(
            // Placeholder that always answers 404.
            "GET /api/v1/lcms/subjects",
            // No permission annotation; lists only the education-unit ids inside the caller's own access scope.
            "GET /api/v1/education-units",
            "GET /api/v1/centers"
    );

    /** GraphQL fields of the student portal (src/features/elearning/**.graphql), as Type.field. */
    static final Set<String> STUDENT_PORTAL_GRAPHQL = Set.of(
            "ElearningQuery.studentDashboard",
            "ElearningQuery.discussionFeed",
            "ElearningQuery.studentClassLeaderboard",
            "ElearningQuery.myTier",
            "ElearningQuery.tierTable",
            "ElearningQuery.myFrames",
            "ElearningQuery.myQuestionThreads",
            "ElearningQuery.questionThread",
            "Mutation.createStudentDiscussion",
            "Mutation.replyStudentDiscussion",
            "Mutation.followStudentDiscussion",
            "Mutation.setStudentDiscussionReaction",
            "Mutation.markStudentAnnouncementRead",
            "Mutation.sendQuestionThreadMessage",
            // Inbox backend for "ask the teacher about this question"; the FE does not call it yet.
            "Mutation.askTeacherAboutQuestion",
            "Mutation.setMyLeaderboardHidden",
            "Mutation.selectFrame",
            "Mutation.acknowledgeTierPromotion"
    );

    /** The caller's own calendar through lms.schedule.read_self (an empty teaching calendar for a learner). */
    static final Set<String> SELF_SERVICE_GRAPHQL = Set.of(
            "LmsQuery.myStudentCalendar",
            "LmsQuery.myTeachingCalendar"
    );

    private static final Set<Integer> DENIED = Set.of(401, 403);
    /** Statuses a request can get before the handler (and its method security) runs. */
    private static final Set<Integer> PRE_HANDLER = Set.of(400, 404, 405, 406, 415, 422);
    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{\\*?([^}:]+)(?::([^}]*))?}");

    static boolean postgresFixtureAvailable() {
        String configured = System.getProperty("erg.test.postgres.url");
        if (configured == null || configured.isBlank()) configured = System.getenv("ERG_TEST_POSTGRES_URL");
        if (configured != null && !configured.isBlank()) return true;
        try { return org.testcontainers.DockerClientFactory.instance().isDockerAvailable(); }
        catch (RuntimeException unavailable) { return false; }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationContext context;
    @Autowired private GraphQlSource graphQlSource;
    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping handlerMapping;

    private final ObjectMapper json = new ObjectMapper();
    private String studentRole;
    private List<String> studentPermissions;

    @BeforeEach
    void loadStudentGrants() {
        studentRole = jdbc.queryForObject("select name from roles where id = ?", String.class, STUDENT_ROLE_ID);
        studentPermissions = jdbc.queryForList("""
                select p.name from role_permissions rp join permissions p on p.id = rp.permission_id
                where rp.role_id = ? order by p.name""", String.class, STUDENT_ROLE_ID);
        assertThat(studentPermissions).as("role_lms_student grants").isNotEmpty();
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void learnerTokenReachesOnlyTheStudentPortalRestApis() throws Exception {
        Map<String, String> outcomes = new TreeMap<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = entry.getKey();
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            boolean multipart = info.getConsumesCondition().getConsumableMediaTypes().stream()
                    .anyMatch(MediaType.MULTIPART_FORM_DATA::includes);
            for (String pattern : info.getPatternValues()) {
                for (RequestMethod method : methods.isEmpty() ? Set.of(RequestMethod.GET) : methods) {
                    String key = method + " " + pattern;
                    outcomes.put(key, restOutcome(method, pattern, multipart, entry.getValue()));
                }
            }
        }
        assertThat(outcomes).as("REST mappings").hasSizeGreaterThan(100);

        Map<String, String> leaked = outcomes.entrySet().stream()
                .filter(e -> !STUDENT_PORTAL_REST.contains(e.getKey()) && !SELF_SERVICE_REST.contains(e.getKey())
                        && !REVIEWED_REST.contains(e.getKey()) && e.getValue().startsWith("REACHED"))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, TreeMap::new));
        Map<String, String> blocked = outcomes.entrySet().stream()
                .filter(e -> STUDENT_PORTAL_REST.contains(e.getKey()) && !e.getValue().startsWith("REACHED"))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, TreeMap::new));

        assertThat(outcomes.keySet()).as("allowlisted REST mappings exist").containsAll(STUDENT_PORTAL_REST);
        assertThat(leaked).as("learner reaches REST APIs outside the student allowlist").isEmpty();
        assertThat(blocked).as("learner blocked from student portal REST APIs").isEmpty();
    }

    @Test
    void learnerTokenReachesOnlyTheStudentPortalGraphQlFields() throws Exception {
        GraphQLSchema schema = graphQlSource.schema();
        Map<String, String> outcomes = new TreeMap<>();
        for (GraphQLFieldDefinition namespace : schema.getQueryType().getFieldDefinitions()) {
            GraphQLType type = GraphQLTypeUtil.unwrapAll(namespace.getType());
            if (!(type instanceof GraphQLObjectType namespaceType)) continue;
            for (GraphQLFieldDefinition field : namespaceType.getFieldDefinitions()) {
                if (field.getName().equals("namespace") || field.getName().equals("status")) continue;
                String document = "query Matrix { " + namespace.getName() + " { " + selection(field) + " } }";
                outcomes.put(namespaceType.getName() + "." + field.getName(), graphQlOutcome(document));
            }
        }
        for (GraphQLFieldDefinition field : schema.getMutationType().getFieldDefinitions()) {
            outcomes.put("Mutation." + field.getName(), graphQlOutcome("mutation Matrix { " + selection(field) + " }"));
        }

        Map<String, String> leaked = new TreeMap<>(outcomes);
        leaked.keySet().removeAll(STUDENT_PORTAL_GRAPHQL);
        leaked.keySet().removeAll(SELF_SERVICE_GRAPHQL);
        leaked.values().removeIf(outcome -> outcome.startsWith("DENIED"));
        Map<String, String> blocked = new TreeMap<>(outcomes);
        blocked.keySet().retainAll(STUDENT_PORTAL_GRAPHQL);
        blocked.values().removeIf(outcome -> outcome.startsWith("REACHED"));

        assertThat(outcomes.keySet()).as("allowlisted GraphQL fields exist").containsAll(STUDENT_PORTAL_GRAPHQL);
        assertThat(leaked).as("learner reaches GraphQL fields outside the student allowlist").isEmpty();
        assertThat(blocked).as("learner blocked from student portal GraphQL fields").isEmpty();
    }

    private String restOutcome(RequestMethod method, String pattern, boolean multipart, HandlerMethod handler)
            throws Exception {
        int student = perform(method, pattern, multipart, true);
        if (DENIED.contains(student)) return "DENIED " + student;
        int anonymous = perform(method, pattern, multipart, false);
        if (!DENIED.contains(anonymous)) return "PUBLIC " + student;
        if (!PRE_HANDLER.contains(student)) return "REACHED " + student;
        // The request failed binding before method security ran; ask method security directly.
        return invokeAsStudent(handler) ? "REACHED " + student + " (handler invoked)" : "DENIED method security";
    }

    private int perform(RequestMethod method, String pattern, boolean multipart, boolean asStudent) throws Exception {
        String uri = concreteUri(pattern);
        AbstractMockHttpServletRequestBuilder<?> builder = multipart
                ? multipart(HttpMethod.valueOf(method.name()), uri)
                : request(HttpMethod.valueOf(method.name()), uri);
        if (!multipart && method != RequestMethod.GET && method != RequestMethod.DELETE
                && method != RequestMethod.HEAD && method != RequestMethod.OPTIONS) {
            builder.contentType(MediaType.APPLICATION_JSON).content("{}");
        }
        builder.header("X-Tenant-ID", TENANT);
        if (asStudent) studentHeaders(builder);
        return mockMvc.perform(builder).andReturn().getResponse().getStatus();
    }

    private void studentHeaders(AbstractMockHttpServletRequestBuilder<?> builder) {
        builder.header("X-User-ID", STUDENT_USER_ID)
                .header("X-Roles", studentRole)
                .header("X-Permissions", String.join(",", studentPermissions));
    }

    /** True when method security lets the learner into the handler (any failure other than a denial). */
    private boolean invokeAsStudent(HandlerMethod handler) {
        Object bean = handler.getBean() instanceof String name ? context.getBean(name) : handler.getBean();
        Method method = handler.getMethod();
        Object[] args = new Object[method.getParameterCount()];
        Class<?>[] types = method.getParameterTypes();
        for (int i = 0; i < args.length; i++) args[i] = defaultValue(types[i]);
        ErgPrincipal principal = ErgPrincipal.authenticated(STUDENT_USER_ID, "matrix-session", TENANT,
                List.of(studentRole), studentPermissions, List.of(), List.of(), "erg", "", Map.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, studentPermissions.stream().map(p -> new SimpleGrantedAuthority("perm:" + p)).toList()));
        try {
            method.setAccessible(true);
            method.invoke(bean, args);
            return true;
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            return !(cause instanceof AccessDeniedException
                    || cause instanceof ForbiddenException
                    || cause instanceof UnauthorizedException);
        } catch (ReflectiveOperationException | RuntimeException unexpected) {
            return true;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** Records (request bodies) get an all-default instance so ownership checks on their fields can run. */
    private static Object defaultValue(Class<?> type) {
        if (type.isRecord()) {
            try {
                var components = type.getRecordComponents();
                Object[] values = new Object[components.length];
                Class<?>[] componentTypes = new Class<?>[components.length];
                for (int i = 0; i < components.length; i++) {
                    componentTypes[i] = components[i].getType();
                    values[i] = defaultValue(componentTypes[i]);
                }
                var constructor = type.getDeclaredConstructor(componentTypes);
                constructor.setAccessible(true);
                return constructor.newInstance(values);
            } catch (ReflectiveOperationException | RuntimeException unbuildable) {
                return null;
            }
        }
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';
        if (type == long.class) return 0L;
        if (type == double.class) return 0d;
        if (type == float.class) return 0f;
        return type == byte.class ? (byte) 0 : type == short.class ? (short) 0 : 0;
    }

    static String concreteUri(String pattern) {
        Matcher matcher = PATH_VARIABLE.matcher(pattern);
        StringBuilder uri = new StringBuilder();
        while (matcher.find()) {
            String regex = matcher.group(2);
            String value = regex == null ? "x" : regex.split("\\|")[0].replaceAll("[^A-Za-z0-9_-]", "");
            matcher.appendReplacement(uri, value.isEmpty() ? "x" : value);
        }
        matcher.appendTail(uri);
        return uri.toString().replace("/**", "/x").replace("/*", "/x");
    }

    private String graphQlOutcome(String document) throws Exception {
        MockHttpServletRequestBuilder builder = post("/api/v1/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("query", document, "operationName", "Matrix")))
                .header("X-Tenant-ID", TENANT);
        studentHeaders(builder);
        var response = mockMvc.perform(builder).andReturn().getResponse();
        JsonNode body = json.readTree(response.getContentAsString());
        if (response.getStatus() != 200) {
            String code = body.path("errors").path(0).path("extensions").path("code").asString(body.path("code").asString());
            // The GraphQL guard filter answers FORBIDDEN/BAD_REQUEST/RATE_LIMITED before authorization runs.
            return DENIED.contains(response.getStatus()) && !"FORBIDDEN".equals(code)
                    ? "DENIED http " + response.getStatus() + " " + code
                    : "UNVERIFIED http " + response.getStatus() + " " + response.getContentAsString() + " :: " + document;
        }
        JsonNode errors = body.path("errors");
        if (errors.isEmpty()) return "REACHED ok";
        List<String> statuses = new ArrayList<>();
        for (JsonNode error : errors) {
            JsonNode status = error.path("extensions").path("status");
            if (status.isMissingNode()) {
                return "UNVERIFIED " + error.path("message").asString() + " :: " + document;
            }
            statuses.add(status.asString() + " " + error.path("extensions").path("code").asString());
        }
        return statuses.stream().allMatch(s -> s.startsWith("401") || s.startsWith("403"))
                ? "DENIED " + statuses : "REACHED " + statuses;
    }

    private static String selection(GraphQLFieldDefinition field) {
        StringBuilder out = new StringBuilder(field.getName());
        List<String> args = new ArrayList<>();
        for (GraphQLArgument argument : field.getArguments()) {
            if (GraphQLTypeUtil.isNonNull(argument.getType())) {
                args.add(argument.getName() + ": " + literal(argument.getType()));
            }
        }
        if (!args.isEmpty()) out.append('(').append(String.join(", ", args)).append(')');
        GraphQLType type = GraphQLTypeUtil.unwrapAll(field.getType());
        if (type instanceof GraphQLObjectType object) {
            // __typename would trip the introspection guard, so select the first plain field instead.
            out.append(" { ").append(object.getFieldDefinitions().stream()
                    .filter(f -> f.getArguments().stream().noneMatch(a -> GraphQLTypeUtil.isNonNull(a.getType())))
                    .filter(f -> !(GraphQLTypeUtil.unwrapAll(f.getType()) instanceof GraphQLObjectType))
                    .findFirst()
                    .map(GraphQLFieldDefinition::getName)
                    .orElseGet(() -> selection(object.getFieldDefinitions().getFirst()))).append(" }");
        }
        return out.toString();
    }

    private static String literal(GraphQLInputType type) {
        GraphQLType inner = type instanceof GraphQLNonNull nonNull ? nonNull.getWrappedType() : type;
        if (inner instanceof GraphQLList) return "[]";
        if (inner instanceof GraphQLEnumType enumType) return enumType.getValues().getFirst().getName();
        if (inner instanceof GraphQLInputObjectType object) {
            return object.getFieldDefinitions().stream()
                    .filter(f -> GraphQLTypeUtil.isNonNull(f.getType()))
                    .map(f -> f.getName() + ": " + literal(f.getType()))
                    .collect(Collectors.joining(", ", "{", "}"));
        }
        return switch (((GraphQLScalarType) inner).getName()) {
            case "Int" -> "0";
            case "Float" -> "0.0";
            case "Boolean" -> "false";
            default -> "\"x\"";
        };
    }
}
