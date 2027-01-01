package com.erg.ergspringboot.ams.web;

import static com.erg.ergspringboot.ams.web.AmsWeb.ok;
import static com.erg.ergspringboot.ams.web.AmsWeb.principal;

import com.erg.ergspringboot.ams.AmsFieldOperations;
import com.erg.ergspringboot.ams.AmsViews.ActivityPage;
import com.erg.ergspringboot.ams.AmsViews.DepreciationReport;
import com.erg.ergspringboot.ams.AmsViews.Investment;
import com.erg.ergspringboot.ams.AmsViews.RoleUser;
import com.erg.ergspringboot.ams.AmsViews.SheetLink;
import com.erg.ergspringboot.ams.AmsViews.SheetLinkInput;
import com.erg.ergspringboot.ams.authorization.AmsActivityRead;
import com.erg.ergspringboot.ams.authorization.AmsDepreciationClose;
import com.erg.ergspringboot.ams.authorization.AmsDepreciationRead;
import com.erg.ergspringboot.ams.authorization.AmsInvestmentRead;
import com.erg.ergspringboot.ams.authorization.AmsSettingsManage;
import com.erg.ergspringboot.ams.authorization.AmsSheetManage;
import com.erg.ergspringboot.ams.authorization.AmsSheetRead;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Depreciation, its sheet links, and the settings side: activity log and role users. */
@RestController
@RequestMapping(AmsPaths.ROOT)
public class AmsAdminController {

    private final AmsFieldOperations ams;

    public AmsAdminController(AmsFieldOperations ams) {
        this.ams = ams;
    }

    @GetMapping("/depreciation/{period}")
    @AmsDepreciationRead
    public ApiResponse<DepreciationReport> getDepreciation(@PathVariable String period, HttpServletRequest request) {
        return ok("Depreciation loaded", ams.depreciation(principal(), period), request);
    }

    /** Freezes the period: later reads return what was computed now. Closing again returns the same figures. */
    @PostMapping("/depreciation/{period}/close")
    @AmsDepreciationClose
    public ApiResponse<DepreciationReport> closeDepreciation(@PathVariable String period, HttpServletRequest request) {
        return ok("Period closed", ams.closeDepreciation(principal(), period), request);
    }

    /** What was invested per school, category and year, with repairs and the monthly fees of running contracts. */
    @GetMapping("/investment")
    @AmsInvestmentRead
    public ApiResponse<Investment> getInvestment(HttpServletRequest request) {
        return ok("Investment loaded", ams.investment(principal()), request);
    }

    @GetMapping("/sheet-links")
    @AmsSheetRead
    public ApiResponse<List<SheetLink>> listSheetLinks(HttpServletRequest request) {
        return ok("Sheet links loaded", ams.sheetLinks(principal()), request);
    }

    @PostMapping("/sheet-links")
    @AmsSheetManage
    public ApiResponse<SheetLink> addSheetLink(@RequestBody SheetLinkInput input, HttpServletRequest request) {
        return ok("Sheet link added", ams.addSheetLink(principal(), input), request);
    }

    @DeleteMapping("/sheet-links/{id}")
    @AmsSheetManage
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSheetLink(@PathVariable String id) {
        ams.deleteSheetLink(principal(), id);
    }

    @GetMapping("/role-users")
    @AmsSettingsManage
    public ApiResponse<List<RoleUser>> listRoleUsers(HttpServletRequest request) {
        return ok("Role users loaded", ams.roleUsers(principal()), request);
    }

    /** {@code from}/{@code to}: inclusive Vietnam dates (yyyy-MM-dd); {@code actor}: name fragment or user id. */
    @GetMapping("/activity-log")
    @AmsActivityRead
    public ApiResponse<ActivityPage> listActivityLog(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size, @RequestParam(required = false) String actor,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to,
            HttpServletRequest request) {
        return ok("Activity loaded", ams.activityLog(principal(), page, size, actor, from, to), request);
    }
}
