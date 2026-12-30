package com.erg.ergspringboot.timekeeping;

import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentStatus;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolCandidate;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPeriodOptions;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchResult;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchRows;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.admin.SchoolAssignmentService;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Public facade of the extra punch at the school (erg-system#584 part 2), beside {@link TimekeepingOperations}.
 * The caller's principal must come from the security context, never from request input.
 */
@Service
public class SchoolPunchOperations {

    private final SchoolAssignmentService assignments;

    SchoolPunchOperations(SchoolAssignmentService assignments) {
        this.assignments = assignments;
    }

    public List<SchoolAssignment> assignments(ErgPrincipal p, String schoolId, String userId,
            SchoolAssignmentStatus status) {
        return assignments.list(p.tenantId(), SchoolScope.of(p), schoolId, userId, status);
    }

    public SchoolAssignment createAssignment(ErgPrincipal p, SchoolAssignmentCommand command) {
        return assignments.create(p.tenantId(), SchoolScope.of(p), p.userId(), command);
    }

    public SchoolAssignment updateAssignment(ErgPrincipal p, String id, SchoolAssignmentCommand command) {
        return assignments.update(p.tenantId(), SchoolScope.of(p), p.userId(), id, command);
    }

    public SchoolAssignment stopAssignment(ErgPrincipal p, String id) {
        return assignments.stop(p.tenantId(), SchoolScope.of(p), p.userId(), id);
    }

    public List<SchoolCandidate> candidates(ErgPrincipal p, String schoolId) {
        return assignments.candidates(p.tenantId(), SchoolScope.of(p), schoolId);
    }

    public SchoolPeriodOptions periodOptions(ErgPrincipal p, String userId, String schoolId, LocalDate from) {
        return assignments.periodOptions(p.tenantId(), SchoolScope.of(p), userId, schoolId, from);
    }

    // shortcut: contract only until the owner settles the time rules; tracking answers no rows and punching is
    // refused. Replace before this branch is merged.
    public SchoolPunchRows schoolPunches(ErgPrincipal p, LocalDate date, String schoolId) {
        SchoolScope scope = SchoolScope.of(p);
        if (schoolId != null) scope.require(schoolId);
        return new SchoolPunchRows(List.of());
    }

    public SchoolPunchResult punch(ErgPrincipal p, String idempotencyKey, SchoolPunchCommand command) {
        throw new TimekeepingException(HttpStatus.UNPROCESSABLE_ENTITY, "ASSIGNMENT_NOT_FOUND",
                "Hôm nay bạn không phải chấm tại trường này");
    }
}
