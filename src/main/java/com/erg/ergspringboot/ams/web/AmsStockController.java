package com.erg.ergspringboot.ams.web;

import static com.erg.ergspringboot.ams.web.AmsWeb.ok;
import static com.erg.ergspringboot.ams.web.AmsWeb.principal;

import com.erg.ergspringboot.ams.AmsOperations;
import com.erg.ergspringboot.ams.AmsViews.Asset;
import com.erg.ergspringboot.ams.AmsViews.AssetFromLabel;
import com.erg.ergspringboot.ams.AmsViews.BlankLabelBatch;
import com.erg.ergspringboot.ams.AmsViews.CaptureRowInput;
import com.erg.ergspringboot.ams.AmsViews.CaptureSession;
import com.erg.ergspringboot.ams.AmsViews.Category;
import com.erg.ergspringboot.ams.AmsViews.CreateBlankLabels;
import com.erg.ergspringboot.ams.AmsViews.CreateCaptureSession;
import com.erg.ergspringboot.ams.AmsViews.CreateLot;
import com.erg.ergspringboot.ams.AmsViews.CreatePrintJob;
import com.erg.ergspringboot.ams.AmsViews.Dashboard;
import com.erg.ergspringboot.ams.AmsViews.LabelLookup;
import com.erg.ergspringboot.ams.AmsViews.Lot;
import com.erg.ergspringboot.ams.AmsViews.Onboard;
import com.erg.ergspringboot.ams.AmsViews.OnboardResult;
import com.erg.ergspringboot.ams.AmsViews.PairLabel;
import com.erg.ergspringboot.ams.AmsViews.PrintJob;
import com.erg.ergspringboot.ams.authorization.AmsManage;
import com.erg.ergspringboot.ams.authorization.AmsRead;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Dashboard, categories, purchase lots, label printing and pairing, room scans and onboarding. */
@RestController
@RequestMapping(AmsPaths.ROOT)
public class AmsStockController {

    private final AmsOperations ams;

    public AmsStockController(AmsOperations ams) {
        this.ams = ams;
    }

    @GetMapping("/dashboard")
    @AmsRead
    public ApiResponse<Dashboard> getDashboard(HttpServletRequest request) {
        return ok("Dashboard loaded", ams.dashboard(principal()), request);
    }

    @GetMapping("/categories")
    @AmsRead
    public ApiResponse<List<Category>> listCategories(HttpServletRequest request) {
        return ok("Categories loaded", ams.categories(principal()), request);
    }

    @GetMapping("/lots")
    @AmsRead
    public ApiResponse<List<Lot>> listLots(HttpServletRequest request) {
        return ok("Lots loaded", ams.lots(principal()), request);
    }

    @GetMapping("/lots/{id}")
    @AmsRead
    public ApiResponse<Lot> getLot(@PathVariable String id, HttpServletRequest request) {
        return ok("Lot loaded", ams.lot(principal(), id), request);
    }

    @PostMapping("/lots")
    @AmsManage
    public ApiResponse<Lot> createLot(@RequestBody CreateLot command, HttpServletRequest request) {
        return ok("Lot created", ams.createLot(principal(), command), request);
    }

    @PostMapping("/labels/pair")
    @AmsManage
    public ApiResponse<Void> pairLabel(@RequestBody PairLabel command, HttpServletRequest request) {
        ams.pairLabel(principal(), command);
        return ok("Label paired", null, request);
    }

    @PostMapping("/labels/blank")
    @AmsManage
    public ApiResponse<BlankLabelBatch> printBlankLabels(@RequestBody CreateBlankLabels command, HttpServletRequest request) {
        return ok("Blank labels created", ams.printBlankLabels(principal(), command), request);
    }

    @GetMapping("/labels/{token}")
    @AmsRead
    public ApiResponse<LabelLookup> lookupLabel(@PathVariable String token, HttpServletRequest request) {
        return ok("Label looked up", ams.lookupLabel(principal(), token), request);
    }

    @PostMapping("/labels/{token}/asset")
    @AmsManage
    public ApiResponse<Asset> createAssetFromLabel(@PathVariable String token, @RequestBody AssetFromLabel command,
            HttpServletRequest request) {
        return ok("Asset created from label", ams.createAssetFromLabel(principal(), token, command), request);
    }

    @GetMapping("/print-jobs")
    @AmsRead
    public ApiResponse<List<PrintJob>> listPrintJobs(HttpServletRequest request) {
        return ok("Print jobs loaded", ams.printJobs(principal()), request);
    }

    @GetMapping("/print-jobs/{id}")
    @AmsRead
    public ApiResponse<PrintJob> getPrintJob(@PathVariable String id, HttpServletRequest request) {
        return ok("Print job loaded", ams.printJob(principal(), id), request);
    }

    @PostMapping("/print-jobs")
    @AmsManage
    public ApiResponse<PrintJob> createPrintJob(@RequestBody CreatePrintJob command, HttpServletRequest request) {
        return ok("Print job created", ams.createPrintJob(principal(), command), request);
    }

    @GetMapping("/capture-sessions/{id}")
    @AmsRead
    public ApiResponse<CaptureSession> getCaptureSession(@PathVariable String id, HttpServletRequest request) {
        return ok("Capture session loaded", ams.captureSession(principal(), id), request);
    }

    @PostMapping("/capture-sessions")
    @AmsManage
    public ApiResponse<CaptureSession> createCaptureSession(@RequestBody CreateCaptureSession command,
            HttpServletRequest request) {
        return ok("Capture session created", ams.createCaptureSession(principal(), command), request);
    }

    @PostMapping("/capture-sessions/{id}/rows")
    @AmsManage
    public ApiResponse<CaptureSession> reportCaptureRow(@PathVariable String id, @RequestBody CaptureRowInput row,
            HttpServletRequest request) {
        return ok("Capture row stored", ams.reportCapture(principal(), id, row), request);
    }

    @PostMapping("/onboard")
    @AmsManage
    public ApiResponse<OnboardResult> onboardAssets(@RequestBody Onboard command, HttpServletRequest request) {
        return ok("Assets onboarded", ams.onboard(principal(), command), request);
    }
}
