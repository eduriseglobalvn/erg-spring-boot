package com.erg.ergspringboot.timekeeping.web;

import static com.erg.ergspringboot.timekeeping.web.TimekeepingSelfController.ok;
import static com.erg.ergspringboot.timekeeping.web.TimekeepingSelfController.principal;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayCorrectionCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayRecord;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayImportCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayImportPreview;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayImportResult;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SaturdayModeCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SaturdayModeView;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PeriodLockCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PeriodLockView;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PolicyCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PolicyConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PolicyVersions;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PunchReviewCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RecentPunch;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemindCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemindResult;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemoteRuleCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemoteRuleConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ShiftCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ShiftConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.Timesheet;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayDashboard;
import com.erg.ergspringboot.timekeeping.TimekeepingOperations;
import com.erg.ergspringboot.timekeeping.authorization.TimekeepingManage;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import com.erg.ergspringboot.timekeeping.authorization.TimekeepingRead;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Timekeeping administration (A01 today, A02 month sheet and period lock, punch review, A04 configuration).
 * Every route needs timekeeping.manage; the tenant comes from the principal and every id is looked up with it.
 * {@code siteId} on /today is the "Cơ sở" filter, i.e. a school id (alias of {@code schoolId}).
 */
@RestController
@RequestMapping(TimekeepingPaths.ADMIN)
public class TimekeepingAdminController {

    private final TimekeepingOperations timekeeping;

    public TimekeepingAdminController(TimekeepingOperations timekeeping) {
        this.timekeeping = timekeeping;
    }

    @GetMapping("/today")
    @TimekeepingRead
    public ApiResponse<TodayDashboard> today(@RequestParam(required = false) String schoolId,
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            HttpServletRequest request) {
        return ok("Today loaded", timekeeping.adminToday(principal(), schoolId != null ? schoolId : siteId, date),
                request);
    }

    @PostMapping("/remind")
    @TimekeepingManage
    public ApiResponse<RemindResult> remind(@RequestBody RemindCommand command,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey, HttpServletRequest request) {
        return ok("Reminders sent", timekeeping.remind(principal(), command == null ? null : command.userIds(),
                idempotencyKey), request);
    }

    @GetMapping("/timesheet")
    @TimekeepingRead
    public ApiResponse<Timesheet> timesheet(@RequestParam String schoolId, @RequestParam String period,
            @RequestParam(required = false) String team, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
            HttpServletRequest request) {
        return ok("Timesheet loaded", timekeeping.timesheet(principal(), schoolId, period, team, q, page, size), request);
    }

    /** Read-only merge of every school the caller may read; locking stays on the per-school sheet. */
    @GetMapping("/timesheet/all")
    @TimekeepingRead
    public ApiResponse<TimekeepingAdminViews.TimesheetAll> timesheetAll(@RequestParam String period,
            @RequestParam(required = false) String team, @RequestParam(required = false) String q,
            HttpServletRequest request) {
        return ok("Timesheet loaded", timekeeping.timesheetAll(principal(), period, team, q), request);
    }

    @PostMapping("/periods/{period}/lock")
    @TimekeepingManage
    public ApiResponse<PeriodLockView> lock(@PathVariable String period, @RequestBody PeriodLockCommand command,
            HttpServletRequest request) {
        return ok("Period locked", timekeeping.lockPeriod(principal(), command == null ? null : command.schoolId(),
                period, command != null && Boolean.TRUE.equals(command.force())), request);
    }

    @PostMapping("/periods/{period}/reopen")
    @TimekeepingManage
    public ApiResponse<PeriodLockView> reopen(@PathVariable String period, @RequestBody PeriodLockCommand command,
            HttpServletRequest request) {
        return ok("Period reopened", timekeeping.reopenPeriod(principal(), command == null ? null : command.schoolId(),
                period, command == null ? null : command.reason()), request);
    }

    @PostMapping("/punches/{id}/review")
    @TimekeepingManage
    public ApiResponse<RecentPunch> review(@PathVariable String id, @RequestBody PunchReviewCommand command,
            HttpServletRequest request) {
        return ok("Punch reviewed", timekeeping.reviewPunch(principal(), id, command), request);
    }

    /** One person's day with everything known about it: punches, taps that failed, approved requests, corrections. */
    @GetMapping(TimekeepingPaths.PERSON_DAY)
    @TimekeepingRead
    public ApiResponse<DayRecord> dayRecord(@PathVariable String userId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date, HttpServletRequest request) {
        return ok("Day loaded", timekeeping.dayRecord(principal(), userId, date), request);
    }

    @PostMapping(TimekeepingPaths.PERSON_DAY_CORRECTION)
    @TimekeepingManage
    public ApiResponse<DayRecord> correctDay(@PathVariable String userId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody DayCorrectionCommand command, HttpServletRequest request) {
        return ok("Day corrected", timekeeping.correctDay(principal(), userId, date, command), request);
    }

    @GetMapping("/sites")
    @TimekeepingRead
    public ApiResponse<List<SiteConfig>> sites(@RequestParam(required = false) String schoolId,
            HttpServletRequest request) {
        return ok("Sites loaded", timekeeping.sites(principal(), schoolId), request);
    }

    @PostMapping("/sites")
    @TimekeepingManage
    public ApiResponse<SiteConfig> createSite(@RequestBody SiteCommand command, HttpServletRequest request) {
        return ok("Site created", timekeeping.saveSite(principal(), null, command), request);
    }

    @PutMapping("/sites/{id}")
    @TimekeepingManage
    public ApiResponse<SiteConfig> updateSite(@PathVariable String id, @RequestBody SiteCommand command,
            HttpServletRequest request) {
        return ok("Site updated", timekeeping.saveSite(principal(), id, command), request);
    }

    @DeleteMapping("/sites/{id}")
    @TimekeepingManage
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSite(@PathVariable String id) {
        timekeeping.deleteSite(principal(), id);
    }

    @GetMapping("/shifts")
    @TimekeepingRead
    public ApiResponse<List<ShiftConfig>> shifts(@RequestParam(required = false) String schoolId,
            HttpServletRequest request) {
        return ok("Shifts loaded", timekeeping.shifts(principal(), schoolId), request);
    }

    @PostMapping("/shifts")
    @TimekeepingManage
    public ApiResponse<ShiftConfig> createShift(@RequestBody ShiftCommand command, HttpServletRequest request) {
        return ok("Shift created", timekeeping.saveShift(principal(), null, command), request);
    }

    @PutMapping("/shifts/{id}")
    @TimekeepingManage
    public ApiResponse<ShiftConfig> updateShift(@PathVariable String id, @RequestBody ShiftCommand command,
            HttpServletRequest request) {
        return ok("Shift updated", timekeeping.saveShift(principal(), id, command), request);
    }

    @DeleteMapping("/shifts/{id}")
    @TimekeepingManage
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteShift(@PathVariable String id) {
        timekeeping.deleteShift(principal(), id);
    }

    @GetMapping("/company-settings")
    @TimekeepingRead
    public ApiResponse<TimekeepingAdminViews.CompanySettings> companySettings(HttpServletRequest request) {
        return ok("Company settings loaded", timekeeping.companySettings(principal()), request);
    }

    @PutMapping("/company-settings")
    @TimekeepingManage
    public ApiResponse<TimekeepingAdminViews.CompanySettings> saveCompanySettings(
            @RequestBody TimekeepingAdminViews.CompanySettingsCommand command, HttpServletRequest request) {
        return ok("Company settings saved", timekeeping.saveCompanySettings(principal(), command), request);
    }

    @GetMapping("/policies/{schoolId}")
    @TimekeepingRead
    public ApiResponse<PolicyVersions> policy(@PathVariable String schoolId, HttpServletRequest request) {
        return ok("Policy loaded", timekeeping.policy(principal(), schoolId), request);
    }

    @PutMapping("/policies/{schoolId}")
    @TimekeepingManage
    public ApiResponse<PolicyConfig> savePolicy(@PathVariable String schoolId, @RequestBody PolicyCommand command,
            HttpServletRequest request) {
        return ok("Policy saved", timekeeping.savePolicy(principal(), schoolId, command), request);
    }

    @GetMapping(TimekeepingPaths.HOLIDAYS)
    @TimekeepingRead
    public ApiResponse<List<HolidayConfig>> holidays(@RequestParam(required = false) String schoolId,
            @RequestParam(required = false) Integer year, HttpServletRequest request) {
        return ok("Holidays loaded", timekeeping.holidays(principal(), schoolId, year), request);
    }

    @PostMapping(TimekeepingPaths.HOLIDAYS)
    @TimekeepingManage
    public ApiResponse<List<HolidayConfig>> createHoliday(@RequestBody HolidayCommand command, HttpServletRequest request) {
        return ok("Holidays created", timekeeping.createHoliday(principal(), command), request);
    }

    @PutMapping(TimekeepingPaths.HOLIDAY_BY_ID)
    @TimekeepingManage
    public ApiResponse<HolidayConfig> updateHoliday(@PathVariable String id, @RequestBody HolidayCommand command,
            HttpServletRequest request) {
        return ok("Holiday updated", timekeeping.updateHoliday(principal(), id, command), request);
    }

    /** The year's holidays from the uploaded .ics, or from the copy saved with the application when no file is sent. */
    @PostMapping(value = TimekeepingPaths.HOLIDAY_IMPORT_PREVIEW, consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @TimekeepingManage
    public ApiResponse<HolidayImportPreview> holidayImportPreview(@RequestParam int year,
            @RequestPart(name = "file", required = false) MultipartFile file, HttpServletRequest request)
            throws java.io.IOException {
        byte[] bytes = file == null || file.isEmpty() ? null : file.getBytes();
        return ok("Holiday import previewed", timekeeping.holidayImportPreview(principal(), year, bytes), request);
    }

    @PostMapping(TimekeepingPaths.HOLIDAY_IMPORT)
    @TimekeepingManage
    public ApiResponse<HolidayImportResult> importHolidays(@RequestBody HolidayImportCommand command,
            HttpServletRequest request) {
        return ok("Holidays imported", timekeeping.importHolidays(principal(), command), request);
    }

    @GetMapping(TimekeepingPaths.SATURDAY_MODES)
    @TimekeepingRead
    public ApiResponse<List<SaturdayModeView>> saturdayModes(@RequestParam String month, HttpServletRequest request) {
        return ok("Saturday modes loaded", timekeeping.saturdayModes(principal(), month), request);
    }

    @PutMapping(TimekeepingPaths.SATURDAY_MODE_BY_DATE)
    @TimekeepingManage
    public ApiResponse<SaturdayModeView> setSaturdayMode(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody SaturdayModeCommand command, HttpServletRequest request) {
        return ok("Saturday mode saved", timekeeping.setSaturdayMode(principal(), date,
                command == null ? null : command.mode()), request);
    }

    @DeleteMapping(TimekeepingPaths.HOLIDAY_BY_ID)
    @TimekeepingManage
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteHoliday(@PathVariable String id) {
        timekeeping.deleteHoliday(principal(), id);
    }

    @GetMapping("/remote-rules")
    @TimekeepingRead
    public ApiResponse<List<RemoteRuleConfig>> remoteRules(@RequestParam(required = false) String schoolId,
            HttpServletRequest request) {
        return ok("Remote rules loaded", timekeeping.remoteRules(principal(), schoolId), request);
    }

    @PostMapping("/remote-rules")
    @TimekeepingManage
    public ApiResponse<RemoteRuleConfig> createRemoteRule(@RequestBody RemoteRuleCommand command,
            HttpServletRequest request) {
        return ok("Remote rule created", timekeeping.saveRemoteRule(principal(), null, command), request);
    }

    @PutMapping("/remote-rules/{id}")
    @TimekeepingManage
    public ApiResponse<RemoteRuleConfig> updateRemoteRule(@PathVariable String id,
            @RequestBody RemoteRuleCommand command, HttpServletRequest request) {
        return ok("Remote rule updated", timekeeping.saveRemoteRule(principal(), id, command), request);
    }

    @DeleteMapping("/remote-rules/{id}")
    @TimekeepingManage
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRemoteRule(@PathVariable String id) {
        timekeeping.deleteRemoteRule(principal(), id);
    }
}
