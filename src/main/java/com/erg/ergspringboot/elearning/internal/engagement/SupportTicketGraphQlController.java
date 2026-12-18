package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.authorization.ElearningSupportTicketAccess;
import com.erg.ergspringboot.elearning.internal.engagement.SupportTicketService.Actor;
import com.erg.ergspringboot.elearning.internal.engagement.SupportTicketService.Ticket;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/** "Hỏi hệ thống": teachers ask or report, the system staff answer. */
@Controller
public class SupportTicketGraphQlController {

    private final SupportTicketService tickets;
    private final GraphQlAccessSupport accessSupport;

    public SupportTicketGraphQlController(SupportTicketService tickets, GraphQlAccessSupport accessSupport) {
        this.tickets = tickets;
        this.accessSupport = accessSupport;
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "supportTickets")
    @ElearningSupportTicketAccess
    public List<Ticket> supportTickets(@Argument Boolean mine, @Argument String tenantId) {
        return tickets.list(actor(tenantId), !Boolean.FALSE.equals(mine));
    }

    @MutationMapping
    @ElearningSupportTicketAccess
    public Ticket createSupportTicket(@Argument CreateSupportTicketInput input) {
        return tickets.create(actor(input.tenantId()), input.kind(), input.body(), input.classId(), input.studentId(), input.assignmentId());
    }

    @MutationMapping
    @ElearningSupportTicketAccess
    public Ticket replySupportTicket(@Argument String ticketId, @Argument String body, @Argument String tenantId) {
        return tickets.reply(actor(tenantId), ticketId, body);
    }

    @MutationMapping
    @ElearningSupportTicketAccess
    public Ticket setSupportTicketDone(@Argument String ticketId, @Argument boolean done, @Argument String tenantId) {
        return tickets.setDone(actor(tenantId), ticketId, done);
    }

    private Actor actor(String requestedTenantId) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "elearning.discussion.moderate", SupportTicketService.MANAGE, "*");
        return new Actor(accessSupport.verifiedTenantId(principal, requestedTenantId), principal.userId(),
                accessSupport.isAllowed(principal, SupportTicketService.MANAGE, "*"), accessSupport.isWildcardPrincipal(principal));
    }

    public record CreateSupportTicketInput(String tenantId, String kind, String body, String classId, String studentId, String assignmentId) { }
}
