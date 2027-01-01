package com.erg.ergspringboot.ams.web;

import static com.erg.ergspringboot.ams.web.AmsWeb.ok;
import static com.erg.ergspringboot.ams.web.AmsWeb.principal;

import com.erg.ergspringboot.ams.AmsFieldOperations;
import com.erg.ergspringboot.ams.AmsViews.AuditRound;
import com.erg.ergspringboot.ams.AmsViews.AuditRoundInput;
import com.erg.ergspringboot.ams.AmsViews.AuditScanInput;
import com.erg.ergspringboot.ams.AmsViews.Incident;
import com.erg.ergspringboot.ams.AmsViews.IncidentInput;
import com.erg.ergspringboot.ams.AmsViews.IncidentPatch;
import com.erg.ergspringboot.ams.AmsViews.Minutes;
import com.erg.ergspringboot.ams.AmsViews.Movement;
import com.erg.ergspringboot.ams.AmsViews.MovementInput;
import com.erg.ergspringboot.ams.AmsViews.MovementStatusChange;
import com.erg.ergspringboot.ams.AmsViews.Task;
import com.erg.ergspringboot.ams.AmsViews.TaskPatch;
import com.erg.ergspringboot.ams.authorization.AmsIncidentRead;
import com.erg.ergspringboot.ams.authorization.AmsIncidentReport;
import com.erg.ergspringboot.ams.authorization.AmsIncidentResolve;
import com.erg.ergspringboot.ams.authorization.AmsInventoryRead;
import com.erg.ergspringboot.ams.authorization.AmsInventoryRun;
import com.erg.ergspringboot.ams.authorization.AmsMovementManage;
import com.erg.ergspringboot.ams.authorization.AmsMovementRead;
import com.erg.ergspringboot.ams.authorization.AmsTaskManage;
import com.erg.ergspringboot.ams.authorization.AmsTaskRead;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Day-to-day operations: movements with signed minutes, incidents, stocktaking rounds and the work list. */
@RestController
@RequestMapping(AmsPaths.ROOT)
public class AmsOperationsController {

    private final AmsFieldOperations ams;

    public AmsOperationsController(AmsFieldOperations ams) {
        this.ams = ams;
    }

    @GetMapping("/movements")
    @AmsMovementRead
    public ApiResponse<List<Movement>> listMovements(@RequestParam(required = false) String kind, HttpServletRequest request) {
        return ok("Movements loaded", ams.movements(principal(), kind), request);
    }

    @GetMapping("/movements/{id}")
    @AmsMovementRead
    public ApiResponse<Movement> getMovement(@PathVariable String id, HttpServletRequest request) {
        return ok("Movement loaded", ams.movement(principal(), id), request);
    }

    @PostMapping("/movements")
    @AmsMovementManage
    public ApiResponse<Movement> createMovement(@RequestBody MovementInput input, HttpServletRequest request) {
        return ok("Movement created", ams.createMovement(principal(), input), request);
    }

    /** pending_approval, approved, installing or cancelled; repeating the current status changes nothing. */
    @PostMapping("/movements/{id}/status")
    @AmsMovementManage
    public ApiResponse<Movement> changeMovementStatus(@PathVariable String id, @RequestBody MovementStatusChange change,
            HttpServletRequest request) {
        return ok("Movement updated", ams.changeMovementStatus(principal(), id, change.status()), request);
    }

    /** Signature image (JPEG, WebP, PNG, 2 MB) and optional minutes PDF; the assets move when this succeeds. */
    @PostMapping(value = "/movements/{id}/sign", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @AmsMovementManage
    public ApiResponse<Movement> signMovement(@PathVariable String id, @RequestParam("signerName") String signerName,
            @RequestParam("signature") MultipartFile signature,
            @RequestParam(value = "minutes", required = false) MultipartFile minutes, HttpServletRequest request) {
        byte[] pdf = minutes == null || minutes.isEmpty() ? null : AmsWeb.bytes(minutes);
        return ok("Movement signed", ams.signMovement(principal(), id, signerName, AmsWeb.bytes(signature), pdf), request);
    }

    @GetMapping("/minutes")
    @AmsMovementRead
    public ApiResponse<List<Minutes>> listMinutes(HttpServletRequest request) {
        return ok("Minutes loaded", ams.minutes(principal()), request);
    }

    @GetMapping("/incidents")
    @AmsIncidentRead
    public ApiResponse<List<Incident>> listIncidents(@RequestParam(required = false) String status,
            HttpServletRequest request) {
        return ok("Incidents loaded", ams.incidents(principal(), status), request);
    }

    @GetMapping("/incidents/{id}")
    @AmsIncidentRead
    public ApiResponse<Incident> getIncident(@PathVariable String id, HttpServletRequest request) {
        return ok("Incident loaded", ams.incident(principal(), id), request);
    }

    @PostMapping("/incidents")
    @AmsIncidentReport
    public ApiResponse<Incident> reportIncident(@RequestBody IncidentInput input, HttpServletRequest request) {
        return ok("Incident reported", ams.reportIncident(principal(), input), request);
    }

    @PatchMapping("/incidents/{id}")
    @AmsIncidentResolve
    public ApiResponse<Incident> patchIncident(@PathVariable String id, @RequestBody IncidentPatch patch,
            HttpServletRequest request) {
        return ok("Incident updated", ams.patchIncident(principal(), id, patch), request);
    }

    @GetMapping("/audit-rounds")
    @AmsInventoryRead
    public ApiResponse<List<AuditRound>> listAuditRounds(HttpServletRequest request) {
        return ok("Audit rounds loaded", ams.auditRounds(principal()), request);
    }

    @PostMapping("/audit-rounds")
    @AmsInventoryRun
    public ApiResponse<AuditRound> createAuditRound(@RequestBody AuditRoundInput input, HttpServletRequest request) {
        return ok("Audit round created", ams.createAuditRound(principal(), input), request);
    }

    @PostMapping("/audit-rounds/{id}/finish")
    @AmsInventoryRun
    public ApiResponse<AuditRound> finishAuditRound(@PathVariable String id, HttpServletRequest request) {
        return ok("Audit round finished", ams.finishAuditRound(principal(), id), request);
    }

    /** One scan per code and round: a resend answers the round unchanged. */
    @PostMapping("/audit-scans")
    @AmsInventoryRun
    public ApiResponse<AuditRound> recordAuditScan(@RequestBody AuditScanInput input, HttpServletRequest request) {
        return ok("Scan recorded", ams.recordAuditScan(principal(), input), request);
    }

    @GetMapping("/tasks")
    @AmsTaskRead
    public ApiResponse<List<Task>> listTasks(HttpServletRequest request) {
        return ok("Tasks loaded", ams.tasks(principal()), request);
    }

    @PatchMapping("/tasks/{id}")
    @AmsTaskManage
    public ApiResponse<Task> patchTask(@PathVariable String id, @RequestBody TaskPatch patch, HttpServletRequest request) {
        return ok("Task updated", ams.patchTask(principal(), id, patch.status()), request);
    }
}
