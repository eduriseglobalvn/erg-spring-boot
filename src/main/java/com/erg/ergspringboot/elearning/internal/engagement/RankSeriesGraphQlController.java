package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesBackfillResponse;
import com.erg.ergspringboot.elearning.api.RankSeriesResponses.RankSeriesStateResponse;
import com.erg.ergspringboot.elearning.ElearningOperations;
import com.erg.ergspringboot.elearning.api.ElearningCommands.LeaderboardManager;
import com.erg.ergspringboot.elearning.authorization.ElearningLeaderboardManage;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.stereotype.Controller;

/** #272: a teacher cancels or wins a student's promotion series; the admin makes up the series stuck since 17/12/2026. */
@Controller
public class RankSeriesGraphQlController {

    private final ElearningOperations service;
    private final GraphQlAccessSupport accessSupport;

    public RankSeriesGraphQlController(ElearningOperations service, GraphQlAccessSupport accessSupport) {
        this.service = service;
        this.accessSupport = accessSupport;
    }

    /** The student must be a member of a class the manager may open (the same check as the rank history). */
    @MutationMapping
    @ElearningLeaderboardManage
    public RankSeriesStateResponse controlRankSeries(@Argument ControlRankSeriesInput input) {
        return service.controlRankSeries(manager(input.tenantId()), input.classId(), input.studentId(), input.action(), input.reason(),
                input.expectedWins(), input.expectedLosses());
    }

    @MutationMapping
    @ElearningLeaderboardManage
    public RankSeriesBackfillResponse backfillRankSeries(@Argument BackfillRankSeriesInput input) {
        BackfillRankSeriesInput in = input == null ? new BackfillRankSeriesInput(null, false, null) : input;
        LeaderboardManager admin = manager(in.tenantId());
        if (!admin.tenantWide()) throw new ForbiddenException("The rank series make-up requires a tenant-wide admin.");
        return service.backfillRankSeries(admin.tenantId(), admin.userId(), Boolean.TRUE.equals(in.apply()), in.studentId());
    }

    private LeaderboardManager manager(String requestedTenantId) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "elearning.leaderboard.manage", "*");
        return new LeaderboardManager(accessSupport.verifiedTenantId(principal, requestedTenantId), principal.userId(),
                accessSupport.isWildcardPrincipal(principal));
    }

    public record ControlRankSeriesInput(String tenantId, String classId, String studentId, String action, String reason,
                                          int expectedWins, int expectedLosses) { }
    public record BackfillRankSeriesInput(String tenantId, Boolean apply, String studentId) { }
}
