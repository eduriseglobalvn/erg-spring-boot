package com.erg.ergspringboot.ams;

import com.erg.ergspringboot.ams.AmsViews.Asset;
import com.erg.ergspringboot.ams.AmsViews.AssetFromLabel;
import com.erg.ergspringboot.ams.AmsViews.BlankLabelBatch;
import com.erg.ergspringboot.ams.AmsViews.CreateBlankLabels;
import com.erg.ergspringboot.ams.AmsViews.LabelLookup;
import com.erg.ergspringboot.ams.AmsViews.AssetEvent;
import com.erg.ergspringboot.ams.AmsViews.AssetFilter;
import com.erg.ergspringboot.ams.AmsViews.AssetPatch;
import com.erg.ergspringboot.ams.AmsViews.BulkUpdate;
import com.erg.ergspringboot.ams.AmsViews.CaptureRowInput;
import com.erg.ergspringboot.ams.AmsViews.CaptureSession;
import com.erg.ergspringboot.ams.AmsViews.Category;
import com.erg.ergspringboot.ams.AmsViews.CategoryInput;
import com.erg.ergspringboot.ams.AmsViews.CreateCaptureSession;
import com.erg.ergspringboot.ams.AmsViews.CreateLot;
import com.erg.ergspringboot.ams.AmsViews.CreatePrintJob;
import com.erg.ergspringboot.ams.AmsViews.Dashboard;
import com.erg.ergspringboot.ams.AmsViews.Lot;
import com.erg.ergspringboot.ams.AmsViews.Onboard;
import com.erg.ergspringboot.ams.AmsViews.OnboardResult;
import com.erg.ergspringboot.ams.AmsViews.PairLabel;
import com.erg.ergspringboot.ams.AmsViews.Page;
import com.erg.ergspringboot.ams.AmsViews.PhotoView;
import com.erg.ergspringboot.ams.AmsViews.PrintJob;
import com.erg.ergspringboot.ams.AmsViews.PublicAsset;
import com.erg.ergspringboot.ams.internal.AmsActors;
import com.erg.ergspringboot.ams.internal.AssetService;
import com.erg.ergspringboot.ams.internal.BlankLabelService;
import com.erg.ergspringboot.ams.internal.CaptureService;
import com.erg.ergspringboot.ams.internal.LabelService;
import com.erg.ergspringboot.ams.internal.LotService;
import com.erg.ergspringboot.ams.internal.OnboardService;
import com.erg.ergspringboot.ams.internal.OverviewService;
import com.erg.ergspringboot.ams.internal.PhotoService;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Public boundary of the AMS module. Every call takes the verified principal: the tenant and the finance grant
 * come from it, never from the request.
 */
@Service
public class AmsOperations {

    private final AmsActors actors;
    private final AssetService assets;
    private final LotService lots;
    private final LabelService labels;
    private final BlankLabelService blankLabels;
    private final CaptureService captures;
    private final OnboardService onboarding;
    private final OverviewService overview;
    private final PhotoService photos;

    AmsOperations(AmsActors actors, AssetService assets, LotService lots, LabelService labels,
            BlankLabelService blankLabels, CaptureService captures, OnboardService onboarding, OverviewService overview, PhotoService photos) {
        this.actors = actors;
        this.assets = assets;
        this.lots = lots;
        this.labels = labels;
        this.blankLabels = blankLabels;
        this.captures = captures;
        this.onboarding = onboarding;
        this.overview = overview;
        this.photos = photos;
    }

    public Dashboard dashboard(ErgPrincipal p) {
        return overview.dashboard(actors.of(p));
    }

    public List<Category> categories(ErgPrincipal p) {
        return overview.categories(actors.of(p));
    }

    public Category createCategory(ErgPrincipal p, CategoryInput input) {
        return overview.createCategory(actors.of(p), input);
    }

    public Category patchCategory(ErgPrincipal p, String id, CategoryInput input) {
        return overview.patchCategory(actors.of(p), id, input);
    }

    public Page<Asset> listAssets(ErgPrincipal p, AssetFilter filter) {
        return assets.list(actors.of(p), filter);
    }

    public Asset asset(ErgPrincipal p, String id) {
        return assets.get(actors.of(p), id);
    }

    public Asset patchAsset(ErgPrincipal p, String id, AssetPatch patch) {
        return assets.patch(actors.of(p), id, patch);
    }

    public void deleteAsset(ErgPrincipal p, String id) {
        assets.delete(actors.of(p), id);
    }

    public List<AssetEvent> assetEvents(ErgPrincipal p, String id) {
        return assets.events(actors.of(p), id);
    }

    public void bulkUpdate(ErgPrincipal p, BulkUpdate command) {
        assets.bulk(actors.of(p), command);
    }

    public Asset assetByQr(ErgPrincipal p, String tokenOrCode) {
        return assets.byQr(actors.of(p), tokenOrCode);
    }

    /** No session: the QR token is the capability. Reads across tenants under the maintenance scope. */
    public PublicAsset publicAssetByQr(String token) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            return assets.publicByToken(token);
        }
    }

    public PhotoView addPhoto(ErgPrincipal p, String assetId, byte[] bytes) {
        return photos.store(actors.of(p), assetId, bytes);
    }

    public List<PhotoView> photos(ErgPrincipal p, String assetId) {
        return photos.list(actors.of(p), assetId);
    }

    public List<Lot> lots(ErgPrincipal p) {
        return lots.list(actors.of(p));
    }

    public Lot lot(ErgPrincipal p, String id) {
        return lots.get(actors.of(p), id);
    }

    public Lot createLot(ErgPrincipal p, CreateLot command) {
        return lots.create(actors.of(p), command);
    }

    public void pairLabel(ErgPrincipal p, PairLabel command) {
        labels.pair(actors.of(p), command);
    }

    public BlankLabelBatch printBlankLabels(ErgPrincipal p, CreateBlankLabels command) {
        return blankLabels.print(actors.of(p), command);
    }

    public LabelLookup lookupLabel(ErgPrincipal p, String token) {
        return blankLabels.lookup(actors.of(p), token);
    }

    public Asset createAssetFromLabel(ErgPrincipal p, String token, AssetFromLabel command) {
        return blankLabels.createAsset(actors.of(p), token, command);
    }

    public List<PrintJob> printJobs(ErgPrincipal p) {
        return labels.list(actors.of(p));
    }

    public PrintJob printJob(ErgPrincipal p, String id) {
        return labels.get(actors.of(p), id);
    }

    public PrintJob createPrintJob(ErgPrincipal p, CreatePrintJob command) {
        return labels.createJob(actors.of(p), command);
    }

    public CaptureSession captureSession(ErgPrincipal p, String id) {
        return captures.get(actors.of(p), id);
    }

    public CaptureSession createCaptureSession(ErgPrincipal p, CreateCaptureSession command) {
        return captures.create(actors.of(p), command);
    }

    public CaptureSession reportCapture(ErgPrincipal p, String sessionId, CaptureRowInput row) {
        return captures.report(actors.of(p), sessionId, row);
    }

    public OnboardResult onboard(ErgPrincipal p, Onboard command) {
        return onboarding.onboard(actors.of(p), command);
    }
}
