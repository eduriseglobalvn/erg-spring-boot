package com.erg.ergspringboot.lms.internal.readmodel;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.LmsClassScoreBoardResponses.ClassScoreBoardResponse;
import com.erg.ergspringboot.lms.internal.readmodel.LmsClassActivityReader.ClassActivity;
import com.erg.ergspringboot.lms.LmsAcademicRecordOperations;
import com.erg.ergspringboot.lms.LmsClassScoreBoardOperations;
import com.erg.ergspringboot.lms.authorization.LmsClassRead;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/** Scores of a class for its teachers and the training office: needs the grade permission and scope over the class. */
@Controller
public class LmsClassScoreBoardGraphQlController {

    private final LmsClassScoreBoardOperations scoreBoards;
    private final GraphQlAccessSupport accessSupport;
    private final LmsAcademicRecordOperations records;
    private final LmsClassActivityReader activities;

    public LmsClassScoreBoardGraphQlController(LmsClassScoreBoardOperations scoreBoards, GraphQlAccessSupport accessSupport,
            LmsAcademicRecordOperations records, LmsClassActivityReader activities) {
        this.scoreBoards = scoreBoards;
        this.accessSupport = accessSupport;
        this.records = records;
        this.activities = activities;
    }

    @SchemaMapping(typeName = "LmsQuery", field = "classScoreBoard")
    @LmsClassRead
    public ClassScoreBoardResponse classScoreBoard(@Argument ClassScoreBoardInput input) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "lms.grade.read", "lms.manage", "*");
        String tenantId = accessSupport.verifiedTenantId(principal, input.tenantId());
        // Scope is checked against the class's real school, as the class workspace does.
        accessSupport.assertClassScope(principal, input.classId(), records.schoolOfClass(tenantId, input.classId()));
        // Remarks are read past the board's cache so a saved remark shows at once.
        return scoreBoards.scoreBoard(tenantId, input.classId()).withRemarks(records.classRemarks(tenantId, input.classId()));
    }

    @SchemaMapping(typeName = "LmsQuery", field = "classActivity")
    @LmsClassRead
    public ClassActivity classActivity(@Argument ClassActivityInput input) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "lms.grade.read", "lms.manage", "*");
        String tenantId = accessSupport.verifiedTenantId(principal, input.tenantId());
        accessSupport.assertClassScope(principal, input.classId(), records.schoolOfClass(tenantId, input.classId()));
        Instant to = instant(input.to(), Instant.now());
        Instant from = instant(input.from(), to.minus(LmsClassActivityReader.DEFAULT_WINDOW));
        if (!from.isBefore(to)) throw new BadRequestException("from must be before to.");
        return activities.activity(tenantId, input.classId(), from, to);
    }

    private static Instant instant(String value, Instant fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("from and to must be ISO instants.");
        }
    }

    public record ClassActivityInput(String tenantId,
            @jakarta.validation.constraints.NotBlank(message = "classId is required") String classId, String from, String to) {
    }

    public record ClassScoreBoardInput(String tenantId,
            @jakarta.validation.constraints.NotBlank(message = "classId is required") String classId) {
    }
}
