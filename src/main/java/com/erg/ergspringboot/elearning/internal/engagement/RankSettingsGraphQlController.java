package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetRosterStudentResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankEventResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankResetResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankSettingsResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankHistoryResponse;
import com.erg.ergspringboot.elearning.ElearningOperations;
import com.erg.ergspringboot.elearning.api.ElearningCommands.LeaderboardManager;
import com.erg.ergspringboot.elearning.authorization.ElearningLeaderboardManage;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/** BUG-099/100: a student's rank history for teachers, and the tenant's rank resets, events and pause for admins. */
@Controller
public class RankSettingsGraphQlController {

    private final ElearningOperations service;
    private final GraphQlAccessSupport accessSupport;

    public RankSettingsGraphQlController(ElearningOperations service, GraphQlAccessSupport accessSupport) {
        this.service = service;
        this.accessSupport = accessSupport;
    }

    /** BUG-099: every LP change and promotion of one student of a class the manager may open. */
    @SchemaMapping(typeName = "ElearningQuery", field = "studentRankHistory")
    @ElearningLeaderboardManage
    public StudentRankHistoryResponse studentRankHistory(@Argument StudentRankHistoryInput input) {
        return service.studentRankHistory(manager(input.tenantId()), input.classId(), input.studentId());
    }

    /** Who hatched which PET: a teacher in their classes, an admin in every class. */
    @SchemaMapping(typeName = "ElearningQuery", field = "petRoster")
    @ElearningLeaderboardManage
    public List<PetRosterStudentResponse> petRoster(@Argument String classId, @Argument String tenantId) {
        return service.petRoster(manager(tenantId), classId);
    }

    /**
     * BUG-100: any leaderboard manager reads the resets and events. Events are set by whoever runs e-learning for the
     * tenant (admin, Phòng đào tạo: owner's decision 01/01/2027); resets and the pause stay with the platform-wide admin.
     */
    @SchemaMapping(typeName = "ElearningQuery", field = "rankSettings")
    @ElearningLeaderboardManage
    public RankSettingsResponse rankSettings(@Argument String tenantId) {
        return service.rankSettings(manager(tenantId).tenantId());
    }

    @MutationMapping
    @ElearningLeaderboardManage
    public RankResetResponse saveRankReset(@Argument RankResetInput input) {
        LeaderboardManager admin = rankAdmin(input.tenantId());
        return service.saveRankReset(admin.tenantId(), admin.userId(), input.startsOn(), input.name(), input.announcement());
    }

    @MutationMapping
    @ElearningLeaderboardManage
    public boolean deleteRankReset(@Argument String tenantId, @Argument String startsOn) {
        return service.deleteRankReset(rankAdmin(tenantId).tenantId(), startsOn);
    }

    @MutationMapping
    @ElearningLeaderboardManage
    public RankEventResponse saveRankEvent(@Argument RankEventInput input) {
        LeaderboardManager admin = eventAdmin(input.tenantId());
        return service.saveRankEvent(admin.tenantId(), admin.userId(), input.id(), input.title(), input.note(), input.startsAt(),
                input.endsAt(), input.multiplier(), input.kind(), input.species());
    }

    @MutationMapping
    @ElearningLeaderboardManage
    public boolean deleteRankEvent(@Argument String tenantId, @Argument String id) {
        return service.deleteRankEvent(eventAdmin(tenantId).tenantId(), id);
    }

    @MutationMapping
    @ElearningLeaderboardManage
    public RankSettingsResponse setRankPause(@Argument String tenantId, @Argument String scope, @Argument boolean paused) {
        LeaderboardManager admin = rankAdmin(tenantId);
        return service.setRankPause(admin.tenantId(), admin.userId(), scope, paused);
    }

    private LeaderboardManager rankAdmin(String requestedTenantId) {
        LeaderboardManager admin = manager(requestedTenantId);
        if (!accessSupport.isWildcardPrincipal(accessSupport.currentPrincipal())) {
            throw new ForbiddenException("Changing rank resets requires a tenant-wide admin.");
        }
        return admin;
    }

    private LeaderboardManager eventAdmin(String requestedTenantId) {
        LeaderboardManager admin = manager(requestedTenantId);
        if (!admin.tenantWide()) throw new ForbiddenException("Changing rank events requires managing e-learning for the whole tenant.");
        return admin;
    }

    /** Whoever runs e-learning for the tenant opens every class; other leaderboard managers only their taught classes. */
    private LeaderboardManager manager(String requestedTenantId) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "elearning.leaderboard.manage", "*");
        return new LeaderboardManager(accessSupport.verifiedTenantId(principal, requestedTenantId), principal.userId(),
                accessSupport.runsElearningForTenant(principal));
    }

    public record StudentRankHistoryInput(String tenantId, String classId, String studentId) { }
    public record RankResetInput(String tenantId, String startsOn, String name, String announcement) { }
    public record RankEventInput(String tenantId, String id, String title, String note, String startsAt, String endsAt,
                                 Double multiplier, String kind, String species) { }
}
