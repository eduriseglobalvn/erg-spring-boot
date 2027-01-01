package com.erg.ergspringboot.ams.web;

import static com.erg.ergspringboot.ams.web.AmsWeb.ok;
import static com.erg.ergspringboot.ams.web.AmsWeb.principal;

import com.erg.ergspringboot.ams.AmsOperations;
import com.erg.ergspringboot.ams.AmsViews.Asset;
import com.erg.ergspringboot.ams.AmsViews.AssetEvent;
import com.erg.ergspringboot.ams.AmsViews.AssetFilter;
import com.erg.ergspringboot.ams.AmsViews.AssetPatch;
import com.erg.ergspringboot.ams.AmsViews.BulkUpdate;
import com.erg.ergspringboot.ams.AmsViews.Page;
import com.erg.ergspringboot.ams.AmsViews.PhotoView;
import com.erg.ergspringboot.ams.authorization.AmsAssetDelete;
import com.erg.ergspringboot.ams.authorization.AmsAssetManage;
import com.erg.ergspringboot.ams.authorization.AmsAssetRead;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Assets: list, detail, edit, delete, history, bulk edit, photos, and the QR scan lookup. */
@RestController
@RequestMapping(AmsPaths.ROOT)
public class AmsAssetController {

    private final AmsOperations ams;

    public AmsAssetController(AmsOperations ams) {
        this.ams = ams;
    }

    @GetMapping("/assets")
    @AmsAssetRead
    public ApiResponse<Page<Asset>> listAssets(@RequestParam(required = false) String q,
            @RequestParam(required = false) String status, @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String schoolId, @RequestParam(required = false) String roomId,
            @RequestParam(required = false) String lotId, @RequestParam(required = false) String ownership,
            @RequestParam(required = false) String warranty, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size, HttpServletRequest request) {
        AssetFilter filter = new AssetFilter(q, status, categoryId, schoolId, roomId, lotId, ownership, warranty, page, size);
        return ok("Assets loaded", ams.listAssets(principal(), filter), request);
    }

    @GetMapping("/assets/{id}")
    @AmsAssetRead
    public ApiResponse<Asset> getAsset(@PathVariable String id, HttpServletRequest request) {
        return ok("Asset loaded", ams.asset(principal(), id), request);
    }

    @PatchMapping("/assets/{id}")
    @AmsAssetManage
    public ApiResponse<Asset> patchAsset(@PathVariable String id, @RequestBody AssetPatch patch, HttpServletRequest request) {
        return ok("Asset updated", ams.patchAsset(principal(), id, patch), request);
    }

    @DeleteMapping("/assets/{id}")
    @AmsAssetDelete
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAsset(@PathVariable String id) {
        ams.deleteAsset(principal(), id);
    }

    @GetMapping("/assets/{id}/events")
    @AmsAssetRead
    public ApiResponse<List<AssetEvent>> assetEvents(@PathVariable String id, HttpServletRequest request) {
        return ok("Asset history loaded", ams.assetEvents(principal(), id), request);
    }

    @PostMapping("/assets/bulk")
    @AmsAssetManage
    public ApiResponse<Void> bulkUpdateAssets(@RequestBody BulkUpdate command, HttpServletRequest request) {
        ams.bulkUpdate(principal(), command);
        return ok("Assets updated", null, request);
    }

    @GetMapping("/assets/{id}/photos")
    @AmsAssetRead
    public ApiResponse<List<PhotoView>> assetPhotos(@PathVariable String id, HttpServletRequest request) {
        return ok("Photos loaded", ams.photos(principal(), id), request);
    }

    @PostMapping(value = "/assets/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @AmsAssetManage
    public ApiResponse<PhotoView> addAssetPhoto(@PathVariable String id, @RequestParam("photo") MultipartFile photo,
            HttpServletRequest request) {
        return ok("Photo stored", ams.addPhoto(principal(), id, AmsWeb.bytes(photo)), request);
    }

    /** Authenticated scan: the full asset, by QR token or printed code. */
    @GetMapping("/qr/{token}")
    @AmsAssetRead
    public ApiResponse<Asset> getAssetByQr(@PathVariable String token, HttpServletRequest request) {
        return ok("Asset loaded", ams.assetByQr(principal(), token), request);
    }
}
