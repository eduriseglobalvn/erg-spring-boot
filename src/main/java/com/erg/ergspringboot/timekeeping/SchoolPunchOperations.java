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
import com.erg.ergspringboot.timekeeping.internal.school.SchoolPunchService;
import com.erg.ergspringboot.timekeeping.internal.school.SchoolTrackingService;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Public facade of the extra punch at the school (erg-system#584 part 2), beside {@link TimekeepingOperations}.
 * The caller's principal must come from the security context, never from request input.
 */
@Service
public class SchoolPunchOperations {

    private final SchoolAssignmentService assignments;

    private final SchoolPunchService punches;
    private final SchoolTrackingService tracking;

    SchoolPunchOperations(SchoolAssignmentService assignments, SchoolPunchService punches,
            SchoolTrackingService tracking) {
        this.assignments = assignments;
        this.punches = punches;
        this.tracking = tracking;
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

    public SchoolPunchRows schoolPunches(ErgPrincipal p, LocalDate date, String schoolId) {
        return new SchoolPunchRows(tracking.tracking(p.tenantId(), SchoolScope.of(p), date, schoolId));
    }

    public SchoolPunchResult punch(ErgPrincipal p, String idempotencyKey, SchoolPunchCommand command) {
        return punches.punch(p.tenantId(), p.userId(), idempotencyKey, command);
    }
}
