package com.erg.ergspringboot.timekeeping.web;

import static com.erg.ergspringboot.timekeeping.web.TimekeepingSelfController.ok;
import static com.erg.ergspringboot.timekeeping.web.TimekeepingSelfController.principal;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.timekeeping.SchoolPunchOperations;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentStatus;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolCandidate;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPeriodOptions;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchResult;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchRows;
import com.erg.ergspringboot.timekeeping.authorization.TimekeepingManage;
import com.erg.ergspringboot.timekeeping.authorization.TimekeepingRead;
import com.erg.ergspringboot.timekeeping.authorization.TimekeepingSelf;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The extra punch at the school: the admin's assignments and tracking, and the caller's own punch. */
@RestController
public class SchoolPunchController {

    private static final String ASSIGNMENTS = TimekeepingPaths.ADMIN + "/school-assignments";

    private final SchoolPunchOperations schoolPunches;

    public SchoolPunchController(SchoolPunchOperations schoolPunches) {
        this.schoolPunches = schoolPunches;
    }

    @GetMapping(ASSIGNMENTS)
    @TimekeepingRead
    public ApiResponse<List<SchoolAssignment>> schoolAssignments(@RequestParam(required = false) String schoolId,
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) SchoolAssignmentStatus status, HttpServletRequest request) {
        return ok("School assignments loaded",
                schoolPunches.assignments(principal(), schoolId, userId, status), request);
    }

    @PostMapping(ASSIGNMENTS)
    @TimekeepingManage
    public ApiResponse<SchoolAssignment> createSchoolAssignment(@RequestBody SchoolAssignmentCommand command,
            HttpServletRequest request) {
        return ok("School assignment created", schoolPunches.createAssignment(principal(), command), request);
    }

    @PutMapping(ASSIGNMENTS + "/{id}")
    @TimekeepingManage
    public ApiResponse<SchoolAssignment> updateSchoolAssignment(@PathVariable String id, @RequestBody SchoolAssignmentCommand command,
            HttpServletRequest request) {
        return ok("School assignment saved", schoolPunches.updateAssignment(principal(), id, command), request);
    }

    @PostMapping(ASSIGNMENTS + "/{id}/stop")
    @TimekeepingManage
    public ApiResponse<SchoolAssignment> stopSchoolAssignment(@PathVariable String id, HttpServletRequest request) {
        return ok("School assignment stopped", schoolPunches.stopAssignment(principal(), id), request);
    }

    @GetMapping(ASSIGNMENTS + "/candidates")
    @TimekeepingRead
    public ApiResponse<List<SchoolCandidate>> schoolPunchCandidates(@RequestParam String schoolId, HttpServletRequest request) {
        return ok("Candidates loaded", schoolPunches.candidates(principal(), schoolId), request);
    }

    @GetMapping(ASSIGNMENTS + "/period-options")
    @TimekeepingRead
    public ApiResponse<SchoolPeriodOptions> schoolPeriodOptions(@RequestParam String userId, @RequestParam String schoolId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            HttpServletRequest request) {
        return ok("Periods loaded", schoolPunches.periodOptions(principal(), userId, schoolId, from), request);
    }

    @GetMapping(TimekeepingPaths.ADMIN + "/school-punches")
    @TimekeepingRead
    public ApiResponse<SchoolPunchRows> schoolPunchTracking(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String schoolId, HttpServletRequest request) {
        return ok("School punches loaded", schoolPunches.schoolPunches(principal(), date, schoolId), request);
    }

    @PostMapping(TimekeepingPaths.ME + "/school-punches")
    @TimekeepingSelf
    public ApiResponse<SchoolPunchResult> schoolPunch(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody SchoolPunchCommand command, HttpServletRequest request) {
        return ok("Punch recorded", schoolPunches.punch(principal(), idempotencyKey, command), request);
    }
}
