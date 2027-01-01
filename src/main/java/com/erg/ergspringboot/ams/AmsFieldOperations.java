package com.erg.ergspringboot.ams;

import com.erg.ergspringboot.ams.AmsViews.ActivityPage;
import com.erg.ergspringboot.ams.AmsViews.AuditRound;
import com.erg.ergspringboot.ams.AmsViews.AuditRoundInput;
import com.erg.ergspringboot.ams.AmsViews.AuditScanInput;
import com.erg.ergspringboot.ams.AmsViews.StaffRef;
import com.erg.ergspringboot.ams.AmsViews.AuditLostInput;
import com.erg.ergspringboot.ams.AmsViews.AuditMissing;
import com.erg.ergspringboot.ams.AmsViews.Contract;
import com.erg.ergspringboot.ams.AmsViews.ContractInput;
import com.erg.ergspringboot.ams.AmsViews.DepreciationReport;
import com.erg.ergspringboot.ams.AmsViews.Investment;
import com.erg.ergspringboot.ams.AmsViews.Incident;
import com.erg.ergspringboot.ams.AmsViews.IncidentInput;
import com.erg.ergspringboot.ams.AmsViews.IncidentPatch;
import com.erg.ergspringboot.ams.AmsViews.Minutes;
import com.erg.ergspringboot.ams.AmsViews.Movement;
import com.erg.ergspringboot.ams.AmsViews.MovementInput;
import com.erg.ergspringboot.ams.AmsViews.RoleUser;
import com.erg.ergspringboot.ams.AmsViews.Room;
import com.erg.ergspringboot.ams.AmsViews.RoomInput;
import com.erg.ergspringboot.ams.AmsViews.School;
import com.erg.ergspringboot.ams.AmsViews.SheetLink;
import com.erg.ergspringboot.ams.AmsViews.SheetLinkInput;
import com.erg.ergspringboot.ams.AmsViews.Task;
import com.erg.ergspringboot.ams.internal.AdminService;
import com.erg.ergspringboot.ams.internal.InvestmentService;
import com.erg.ergspringboot.ams.internal.AmsActors;
import com.erg.ergspringboot.ams.internal.AuditService;
import com.erg.ergspringboot.ams.internal.StaffDirectory;
import com.erg.ergspringboot.ams.internal.AuditGapService;
import com.erg.ergspringboot.ams.internal.ContractService;
import com.erg.ergspringboot.ams.internal.DepreciationService;
import com.erg.ergspringboot.ams.internal.IncidentService;
import com.erg.ergspringboot.ams.internal.MovementService;
import com.erg.ergspringboot.ams.internal.SiteService;
import com.erg.ergspringboot.ams.internal.TaskService;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Second half of the AMS boundary (the first is {@link AmsOperations}): schools, rooms, contracts, movements,
 * incidents, audits, tasks, depreciation and the admin views. Same rule: the principal is the only source of tenant
 * and grants.
 */
@Service
public class AmsFieldOperations {

    private final AmsActors actors;
    private final SiteService sites;
    private final ContractService contracts;
    private final MovementService movements;
    private final IncidentService incidents;
    private final AuditService audits;
    private final TaskService tasks;
    private final DepreciationService depreciation;
    private final AdminService admin;
    private final InvestmentService investment;
    private final AuditGapService auditGaps;
    private final StaffDirectory staff;

    AmsFieldOperations(AmsActors actors, SiteService sites, ContractService contracts, MovementService movements,
            IncidentService incidents, AuditService audits, TaskService tasks, DepreciationService depreciation,
            AdminService admin, InvestmentService investment, AuditGapService auditGaps, StaffDirectory staff) {
        this.auditGaps = auditGaps;
        this.staff = staff;
        this.investment = investment;
        this.actors = actors;
        this.sites = sites;
        this.contracts = contracts;
        this.movements = movements;
        this.incidents = incidents;
        this.audits = audits;
        this.tasks = tasks;
        this.depreciation = depreciation;
        this.admin = admin;
    }

    // ---- schools, rooms, contracts ----

    public List<School> schools(ErgPrincipal p) {
        return sites.schools(actors.of(p));
    }

    public School school(ErgPrincipal p, String id) {
        return sites.school(actors.of(p), id);
    }

    public List<Room> rooms(ErgPrincipal p, String schoolId) {
        return sites.rooms(actors.of(p), schoolId);
    }

    public Room room(ErgPrincipal p, String id) {
        return sites.room(actors.of(p), id);
    }

    public Room createRoom(ErgPrincipal p, String schoolId, RoomInput input) {
        return sites.createRoom(actors.of(p), schoolId, input);
    }

    public Room patchRoom(ErgPrincipal p, String id, RoomInput input) {
        return sites.patchRoom(actors.of(p), id, input);
    }

    public void deleteRoom(ErgPrincipal p, String id) {
        sites.deleteRoom(actors.of(p), id);
    }

    public List<Contract> contracts(ErgPrincipal p) {
        return contracts.list(actors.of(p));
    }

    public Contract contract(ErgPrincipal p, String id) {
        return contracts.get(actors.of(p), id);
    }

    public Contract createContract(ErgPrincipal p, ContractInput input) {
        return contracts.create(actors.of(p), input);
    }

    public Contract patchContract(ErgPrincipal p, String id, ContractInput input) {
        return contracts.patch(actors.of(p), id, input);
    }

    public void deleteContract(ErgPrincipal p, String id) {
        contracts.delete(actors.of(p), id);
    }

    public Contract attachContractDocument(ErgPrincipal p, String id, byte[] bytes) {
        return contracts.attachDocument(actors.of(p), id, bytes);
    }

    // ---- movements and minutes ----

    public List<Movement> movements(ErgPrincipal p, String kind) {
        return movements.list(actors.of(p), kind);
    }

    public Movement movement(ErgPrincipal p, String id) {
        return movements.get(actors.of(p), id);
    }

    public Movement createMovement(ErgPrincipal p, MovementInput input) {
        return movements.create(actors.of(p), input);
    }

    public Movement changeMovementStatus(ErgPrincipal p, String id, String status) {
        return movements.changeStatus(actors.of(p), id, status);
    }

    public Movement signMovement(ErgPrincipal p, String id, String signerName, byte[] signature, byte[] minutesPdf) {
        return movements.sign(actors.of(p), id, signerName, signature, minutesPdf);
    }

    public List<Minutes> minutes(ErgPrincipal p) {
        return movements.minutes(actors.of(p));
    }

    // ---- incidents, audits, tasks ----

    public List<Incident> incidents(ErgPrincipal p, String status) {
        return incidents.list(actors.of(p), status);
    }

    public Incident incident(ErgPrincipal p, String id) {
        return incidents.get(actors.of(p), id);
    }

    public Incident reportIncident(ErgPrincipal p, IncidentInput input) {
        return incidents.report(actors.of(p), input);
    }

    public Incident patchIncident(ErgPrincipal p, String id, IncidentPatch patch) {
        return incidents.patch(actors.of(p), id, patch);
    }

    public List<AuditRound> auditRounds(ErgPrincipal p) {
        return audits.list(actors.of(p));
    }

    public AuditRound createAuditRound(ErgPrincipal p, AuditRoundInput input) {
        return audits.create(actors.of(p), input);
    }

    public AuditRound finishAuditRound(ErgPrincipal p, String id) {
        return audits.finish(actors.of(p), id);
    }

    public AuditRound recordAuditScan(ErgPrincipal p, AuditScanInput input) {
        return audits.scan(actors.of(p), input);
    }

    /** Staff accounts a machine can be held or borrowed by. */
    public List<StaffRef> staff(ErgPrincipal p, String query) {
        return staff.search(actors.of(p), query);
    }

    public List<AuditMissing> auditMissing(ErgPrincipal p, String roundId) {
        return auditGaps.missing(actors.of(p), roundId);
    }

    public List<AuditMissing> markAuditLost(ErgPrincipal p, String roundId, AuditLostInput input) {
        return auditGaps.markLost(actors.of(p), roundId, input);
    }

    public List<Task> tasks(ErgPrincipal p) {
        return tasks.list(actors.of(p));
    }

    public Task patchTask(ErgPrincipal p, String id, String status) {
        return tasks.patch(actors.of(p), id, status);
    }

    // ---- finance and admin ----

    public DepreciationReport depreciation(ErgPrincipal p, String period) {
        return depreciation.report(actors.of(p), period);
    }

    public DepreciationReport closeDepreciation(ErgPrincipal p, String period) {
        return depreciation.close(actors.of(p), period);
    }

    public Investment investment(ErgPrincipal p) {
        return investment.report(actors.of(p));
    }

    public List<SheetLink> sheetLinks(ErgPrincipal p) {
        return admin.sheetLinks(actors.of(p));
    }

    public SheetLink addSheetLink(ErgPrincipal p, SheetLinkInput input) {
        return admin.addSheetLink(actors.of(p), input);
    }

    public void deleteSheetLink(ErgPrincipal p, String id) {
        admin.deleteSheetLink(actors.of(p), id);
    }

    public List<RoleUser> roleUsers(ErgPrincipal p) {
        return admin.roleUsers(actors.of(p));
    }

    public ActivityPage activityLog(ErgPrincipal p, Integer page, Integer size, String actor, String from, String to) {
        return admin.activity(actors.of(p), page, size, actor, from, to);
    }
}
