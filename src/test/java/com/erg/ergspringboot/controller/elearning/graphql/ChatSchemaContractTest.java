package com.erg.ergspringboot.controller.elearning.graphql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.authorization.catalog.BusinessRoleCatalog;
import com.erg.ergspringboot.elearning.ChatOperations;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SupportStaffView;
import com.erg.ergspringboot.elearning.web.ChatGraphQlController;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.graphql.GraphQlScalarConfig;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.FileSystemResource;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.graphql.data.method.annotation.support.AnnotatedControllerConfigurer;
import org.springframework.graphql.execution.DefaultExecutionGraphQlService;
import org.springframework.graphql.execution.GraphQlSource;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;
import org.springframework.stereotype.Controller;
import tools.jackson.databind.ObjectMapper;

class ChatSchemaContractTest {

    private static final Path SCHEMA = Path.of("src/main/resources/graphql/schema.graphqls");
    private static final List<String> QUERIES = List.of("chatConversations", "chatMessages", "chatContacts",
            "chatUnreadCount", "chatSupportQueue", "chatReports", "chatReport", "chatSupportContext",
            "chatMyPresenceHidden", "chatSupportStaff", "chatPeerLocks", "chatSupportMembers",
            "chatSanctions", "chatBannedWords");
    private static final List<String> MUTATIONS = List.of("chatOpenDirect", "chatCreateSupport", "chatSend",
            "chatMarkRead", "chatSetHeart", "chatReport", "chatUpdateSupport", "chatResolveReport",
            "chatSetPresenceHidden", "chatReact", "chatCreateGroup", "chatUpdateGroup", "chatSetPeerLock",
            "chatSetSupportMember", "chatHandleReport", "chatLiftLock", "chatUpdateBannedWords");

    /** Stands in for the namespace root owned by the dashboard controller. */
    @Controller
    static class Namespace {
        @QueryMapping
        Object elearning() {
            return Map.of();
        }
    }

    @Test
    void everyChatFieldIsPublishedAndMapped() throws IOException {
        String schema = Files.readString(SCHEMA);
        Method[] methods = ChatGraphQlController.class.getDeclaredMethods();

        assertThat(Arrays.stream(methods).filter(m -> m.isAnnotationPresent(SchemaMapping.class))
                .map(m -> m.getAnnotation(SchemaMapping.class).typeName() + "."
                        + m.getAnnotation(SchemaMapping.class).field()).collect(Collectors.toSet()))
                .containsExactlyInAnyOrderElementsOf(QUERIES.stream().map(q -> "ElearningQuery." + q).toList());
        assertThat(Arrays.stream(methods).filter(m -> m.isAnnotationPresent(MutationMapping.class))
                .map(Method::getName).toList()).containsExactlyInAnyOrderElementsOf(MUTATIONS);
        QUERIES.forEach(field -> assertThat(schema).containsPattern("(?m)^  " + field + "\\("));
        MUTATIONS.forEach(field -> assertThat(schema).containsPattern("(?m)^  " + field + "\\(input: Chat"));
    }

    /** Students hold write_self, teachers only moderate, operations only the support permission. */
    @Test
    void everyChattingRoleHoldsAnAcceptedPermission() {
        for (String role : new String[] {BusinessRoleCatalog.STUDENT, BusinessRoleCatalog.TEACHER}) {
            assertThat(BusinessRoleCatalog.all().stream().filter(r -> r.id().equals(role)).findFirst().orElseThrow()
                    .permissions().stream().map(p -> p.toLowerCase(Locale.ROOT)))
                    .containsAnyOf("elearning.discussion.write_self", "elearning.discussion.moderate");
        }
    }

    @Test
    void argumentsReachTheFacadeAndJsonTravelsAsText() throws IOException {
        ChatOperations chat = mock(ChatOperations.class);
        GraphQlAccessSupport access = mock(GraphQlAccessSupport.class);
        ErgPrincipal principal = mock(ErgPrincipal.class);
        when(principal.userId()).thenReturn("u");
        when(access.currentPrincipal()).thenReturn(principal);
        when(access.verifiedTenantId(principal, null)).thenReturn("t");
        when(access.isAllowed(principal, "support.ticket.manage", "*")).thenReturn(true);
        ObjectMapper mapper = new ObjectMapper();
        ChatActor actor = new ChatActor("t", "u", true);
        when(chat.unreadCount(actor)).thenReturn(7);
        when(chat.send(any(), any(), any(), any(), any(), any())).thenReturn(new MessageView("m", "c", "u", "hi",
                List.of(), List.of(), mapper.readTree("{\"type\":\"discussion\",\"postId\":\"p\"}"), 0, false,
                Instant.EPOCH));
        var graphQl = service(new ChatGraphQlController(chat, access, mapper));

        assertThat(run(graphQl, "query { elearning { chatUnreadCount } }"))
                .isEqualTo(Map.of("elearning", Map.of("chatUnreadCount", 7)));
        assertThat(run(graphQl, """
                mutation { chatSend(input: {conversationId: "c", body: "hi", idempotencyKey: "k",
                    link: "{\\"type\\":\\"discussion\\",\\"postId\\":\\"p\\"}"}) { link createdAt } }
                """)).isEqualTo(Map.of("chatSend",
                        Map.of("link", "{\"type\":\"discussion\",\"postId\":\"p\"}", "createdAt", "1970-01-01T00:00:00Z")));
        verify(chat).send(actor, "c", "hi", null, mapper.readTree("{\"type\":\"discussion\",\"postId\":\"p\"}"), "k");
        assertThat(run(graphQl, "mutation { chatSetPresenceHidden(input: {hidden: true}) }"))
                .isEqualTo(Map.of("chatSetPresenceHidden", true));
        verify(chat).setPresenceHidden(actor, true);
        when(chat.supportContext(actor, "c")).thenReturn("{\"path\": \"/x\"}");
        when(chat.presenceHidden(actor)).thenReturn(true);
        when(chat.supportStaff(actor)).thenReturn(List.of(new SupportStaffView("it", "IT")));
        assertThat(run(graphQl, """
                query { elearning { chatSupportContext(conversationId: "c") chatMyPresenceHidden
                    chatSupportStaff { userId displayName } } }
                """)).isEqualTo(Map.of("elearning", Map.of("chatSupportContext", "{\"path\": \"/x\"}",
                        "chatMyPresenceHidden", true,
                        "chatSupportStaff", List.of(Map.of("userId", "it", "displayName", "IT")))));
    }

    private static Object run(DefaultExecutionGraphQlService graphQl, String document) {
        var response = graphQl.execute(new DefaultExecutionGraphQlRequest(document, null, null, null, "1", null)).block();
        assertThat(response.getErrors()).isEmpty();
        return response.getData();
    }

    private static DefaultExecutionGraphQlService service(ChatGraphQlController controller) {
        var context = new AnnotationConfigApplicationContext();
        context.registerBean(ChatGraphQlController.class, () -> controller);
        context.registerBean(Namespace.class);
        context.refresh();
        var controllers = new AnnotatedControllerConfigurer();
        controllers.setApplicationContext(context);
        controllers.afterPropertiesSet();
        return new DefaultExecutionGraphQlService(GraphQlSource.schemaResourceBuilder()
                .schemaResources(new FileSystemResource(SCHEMA))
                .configureRuntimeWiring(new GraphQlScalarConfig().dateScalars())
                .configureRuntimeWiring(controllers)
                .build());
    }
}
