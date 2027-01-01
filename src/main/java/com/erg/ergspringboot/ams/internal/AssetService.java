package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.Asset;
import com.erg.ergspringboot.ams.AmsViews.AssetEvent;
import com.erg.ergspringboot.ams.AmsViews.AssetFilter;
import com.erg.ergspringboot.ams.AmsViews.AssetPatch;
import com.erg.ergspringboot.ams.AmsViews.BulkChanges;
import com.erg.ergspringboot.ams.AmsViews.BulkUpdate;
import com.erg.ergspringboot.ams.AmsViews.Page;
import com.erg.ergspringboot.ams.AmsViews.PublicAsset;
import com.erg.ergspringboot.ams.AssetOwnership;
import com.erg.ergspringboot.ams.AssetStatus;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetEventRepository;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsContractRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Asset list, detail, edit, delete, bulk edit, history and QR lookup. */
@Service
public class AssetService {

    static final int MAX_PAGE_SIZE = 200;
    static final int DEFAULT_PAGE_SIZE = 25;
    static final int MAX_BULK = 500;

    private final AmsAssetRepository assets;
    private final AmsAssetEventRepository events;
    private final AmsCategoryRepository categories;
    private final AmsContractRepository contracts;
    private final EducationUnitRepository schools;
    private final AssetMapper mapper;
    private final EventRecorder recorder;
    private final PhotoService photos;
    private final ActivityLog activity;
    private final Clock clock;

    AssetService(AmsAssetRepository assets, AmsAssetEventRepository events, AmsCategoryRepository categories,
            AmsContractRepository contracts, EducationUnitRepository schools, AssetMapper mapper,
            EventRecorder recorder, PhotoService photos, ActivityLog activity, Clock clock) {
        this.assets = assets;
        this.events = events;
        this.categories = categories;
        this.contracts = contracts;
        this.schools = schools;
        this.mapper = mapper;
        this.recorder = recorder;
        this.photos = photos;
        this.activity = activity;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<Asset> list(Actor actor, AssetFilter filter) {
        int page = Math.max(filter.page() == null ? 0 : filter.page(), 0);
        int size = Math.min(Math.max(filter.size() == null ? DEFAULT_PAGE_SIZE : filter.size(), 1), MAX_PAGE_SIZE);
        Set<String> schoolIds = Set.of();
        if (filter.q() != null && !filter.q().isBlank()) {
            String needle = filter.q().trim().toLowerCase(Locale.ROOT);
            schoolIds = schools.findByTenantIdOrderByNameAsc(actor.tenantId()).stream()
                    .filter(s -> s.getName() != null && s.getName().toLowerCase(Locale.ROOT).contains(needle))
                    .map(s -> s.getId()).collect(Collectors.toSet());
        }
        LocalDate today = LocalDate.now(clock.withZone(AssetMapper.VIETNAM));
        var result = assets.findAll(AssetSpecs.of(actor.tenantId(), filter, schoolIds, today),
                PageRequest.of(page, size, Sort.by("code")));
        return new Page<>(mapper.views(result.getContent(), actor), result.getTotalElements(), page, size);
    }

    @Transactional(readOnly = true)
    public Asset get(Actor actor, String id) {
        return mapper.view(find(actor, id), actor);
    }

    @Transactional(readOnly = true)
    public List<AssetEvent> events(Actor actor, String id) {
        find(actor, id);
        return events.findByTenantIdAndAssetIdOrderByAtDescCreatedAtDesc(actor.tenantId(), id).stream()
                .map(e -> new AssetEvent(e.getId(), e.getAssetId(), e.getAt(), e.getKind(), e.getTitle(),
                        e.getActorName(), e.getRefCode())).toList();
    }

    /** By QR token, or by printed code (the scanner may read either). */
    @Transactional(readOnly = true)
    public Asset byQr(Actor actor, String tokenOrCode) {
        AmsAsset asset = assets.findByTenantIdAndQrToken(actor.tenantId(), tokenOrCode)
                .or(() -> assets.findByTenantIdAndCode(actor.tenantId(), tokenOrCode.trim().toUpperCase(Locale.ROOT)))
                .orElseThrow(AssetService::notFound);
        return mapper.view(asset, actor);
    }

    /** Public scan page: the token is the capability; run under the maintenance tenant scope. */
    @Transactional(readOnly = true)
    public PublicAsset publicByToken(String token) {
        if (!QrTokens.looksLikeToken(token)) throw notFound();
        AmsAsset asset = assets.findByQrToken(token).orElseThrow(AssetService::notFound);
        String category = categories.findById(asset.getCategoryId()).map(c -> c.getName()).orElse(null);
        String school = asset.getSchoolId() == null ? null
                : schools.findById(asset.getSchoolId()).map(s -> s.getName()).orElse(null);
        return new PublicAsset(asset.getCode(), category, asset.getModel(), asset.getStatus(), school);
    }

    @Transactional
    public Asset patch(Actor actor, String id, AssetPatch p) {
        AmsAsset asset = find(actor, id);
        List<String> changed = new ArrayList<>();
        if (p.model() != null) {
            if (p.model().isBlank()) throw AmsException.invalid("Model không được để trống");
            asset.setModel(limit(p.model(), 255, "Model"));
            changed.add("model");
        }
        if (p.serial() != null) {
            String serial = blankToNull(limit(p.serial(), 128, "Serial"));
            if (serial != null) requireSerialFree(actor, serial, asset.getId());
            asset.setSerial(serial);
            changed.add("serial");
        }
        if (p.boardUuid() != null) {
            asset.setBoardUuid(blankToNull(limit(p.boardUuid(), 64, "Board UUID")));
            changed.add("boardUuid");
        }
        if (p.status() != null) {
            AssetStatus status = AssetStatus.parse(p.status());
            if (status == AssetStatus.DEPLOYED || status == AssetStatus.LENT) {
                throw AmsException.conflict("AMS_USE_MOVEMENT", "Trạng thái này chỉ đổi qua phiếu xuất/bàn giao");
            }
            asset.setStatus(status.wire());
            changed.add("status");
        }
        applyShared(actor, asset, p.ownership(), p.ownerUserName(), p.contractId(), p.warrantyUntil(), p.cost(),
                p.depreciationMonths(), p.note(), changed);
        if (p.purchaseDate() != null) {
            asset.setPurchaseDate(p.purchaseDate());
            changed.add("purchaseDate");
        }
        if (p.acceptanceDate() != null) {
            asset.setAcceptanceDate(p.acceptanceDate());
            changed.add("acceptanceDate");
        }
        if (!changed.isEmpty()) {
            assets.save(asset);
            recorder.record(actor, asset, EventKind.EDITED, "Cập nhật: " + String.join(", ", changed), null);
            activity.record(actor, "asset.update", "asset", asset.getId(), "Sửa " + asset.getCode() + ": " + String.join(", ", changed));
        }
        return mapper.view(asset, actor);
    }

    @Transactional
    public void delete(Actor actor, String id) {
        AmsAsset asset = find(actor, id);
        if (AssetStatus.DEPLOYED.wire().equals(asset.getStatus()) || AssetStatus.LENT.wire().equals(asset.getStatus())) {
            throw AmsException.conflict("AMS_ASSET_IN_USE", "Tài sản đang được sử dụng, hãy thu hồi trước khi xoá");
        }
        photos.forgetAsset(actor, asset.getId());
        assets.delete(asset);
        activity.record(actor, "asset.delete", "asset", id, "Xoá " + asset.getCode());
    }

    /** All or nothing: one missing id rejects the whole call. Retrying the same call changes nothing more. */
    @Transactional
    public void bulk(Actor actor, BulkUpdate command) {
        if (command == null || command.assetIds() == null || command.assetIds().isEmpty() || command.changes() == null) {
            throw AmsException.invalid("Cần chọn tài sản và nội dung thay đổi");
        }
        Set<String> ids = new LinkedHashSet<>(command.assetIds());
        if (ids.size() > MAX_BULK) throw AmsException.invalid("Tối đa " + MAX_BULK + " tài sản mỗi lần");
        Map<String, AmsAsset> found = assets.findByTenantIdAndIdIn(actor.tenantId(), ids).stream()
                .collect(Collectors.toMap(AmsAsset::getId, a -> a));
        if (found.size() != ids.size()) {
            throw AmsException.notFound("AMS_ASSET_NOT_FOUND", "Có tài sản không tồn tại trong danh sách chọn");
        }
        BulkChanges c = command.changes();
        List<String> changed = new ArrayList<>();
        for (AmsAsset asset : found.values()) {
            changed.clear();
            applyShared(actor, asset, c.ownership(), c.ownerUserName(), c.contractId(), c.warrantyUntil(), c.cost(),
                    c.depreciationMonths(), c.note(), changed);
        }
        if (changed.isEmpty()) throw AmsException.invalid("Không có thay đổi nào");
        assets.saveAll(found.values());
        recorder.recordAll(actor, found.values(), EventKind.EDITED, "Sửa hàng loạt: " + String.join(", ", changed), null);
        activity.record(actor, "asset.bulk", "asset", "bulk", "Sửa hàng loạt " + found.size() + " tài sản: " + String.join(", ", changed));
    }

    /** Fields editable one by one and in bulk. Money fields need ams.cost.edit (or the older ams.finance). */
    private void applyShared(Actor actor, AmsAsset asset, String ownership, String ownerUserName, String contractId,
            LocalDate warrantyUntil, Long cost, Integer depreciationMonths, String note, List<String> changed) {
        if (ownership != null) {
            asset.setOwnership(AssetOwnership.parse(ownership).wire());
            changed.add("ownership");
        }
        if (ownerUserName != null) {
            asset.setOwnerUserName(blankToNull(limit(ownerUserName, 255, "Người giữ")));
            changed.add("ownerUserName");
        }
        if (contractId != null) {
            String id = blankToNull(contractId);
            if (id != null && contracts.findByIdAndTenantId(id, actor.tenantId()).isEmpty()) {
                throw AmsException.invalid("Hợp đồng không tồn tại");
            }
            asset.setContractId(id);
            changed.add("contractId");
        }
        if (warrantyUntil != null) {
            asset.setWarrantyUntil(warrantyUntil);
            changed.add("warrantyUntil");
        }
        if (cost != null) {
            requireFinance(actor);
            if (cost < 0) throw AmsException.invalid("Giá trị không được âm");
            asset.setCost(cost);
            changed.add("cost");
        }
        if (depreciationMonths != null) {
            requireFinance(actor);
            if (depreciationMonths < 1 || depreciationMonths > 240) throw AmsException.invalid("Số tháng khấu hao từ 1 đến 240");
            asset.setDepreciationMonths(depreciationMonths);
            changed.add("depreciationMonths");
        }
        if (note != null) {
            asset.setNote(blankToNull(note));
            changed.add("note");
        }
    }

    private void requireSerialFree(Actor actor, String serial, String assetId) {
        assets.findByTenantIdAndSerialIgnoreCase(actor.tenantId(), serial).filter(other -> !other.getId().equals(assetId))
                .ifPresent(other -> {
                    throw AmsException.conflict("AMS_SERIAL_DUPLICATE", "Serial đã gắn với tài sản " + other.getCode());
                });
    }

    static void requireFinance(Actor actor) {
        if (!actor.costEdit()) {
            throw new AmsException(HttpStatus.FORBIDDEN, "AMS_FINANCE_REQUIRED", "Cần quyền tài chính để sửa giá trị");
        }
    }

    private AmsAsset find(Actor actor, String id) {
        return assets.findByIdAndTenantId(id, actor.tenantId()).orElseThrow(AssetService::notFound);
    }

    private static AmsException notFound() {
        return AmsException.notFound("AMS_ASSET_NOT_FOUND", "Không tìm thấy tài sản");
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static String limit(String value, int max, String what) {
        if (value != null && value.trim().length() > max) throw AmsException.invalid(what + " tối đa " + max + " ký tự");
        return value == null ? null : value.trim();
    }
}
