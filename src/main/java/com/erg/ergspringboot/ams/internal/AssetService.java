package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.StaffRef;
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
import com.erg.ergspringboot.ams.persistence.AmsDepreciationRowRepository;
import com.erg.ergspringboot.ams.persistence.AmsMovementItemRepository;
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
    private final StaffDirectory staff;
    private final AmsMovementItemRepository movementItems;
    private final AmsDepreciationRowRepository closedRows;
    private final EducationUnitRepository schools;
    private final AssetMapper mapper;
    private final EventRecorder recorder;
    private final PhotoService photos;
    private final ActivityLog activity;
    private final Clock clock;

    AssetService(AmsAssetRepository assets, AmsAssetEventRepository events, AmsCategoryRepository categories,
            AmsContractRepository contracts, AmsMovementItemRepository movementItems,
            AmsDepreciationRowRepository closedRows, EducationUnitRepository schools, AssetMapper mapper,
            EventRecorder recorder, PhotoService photos, ActivityLog activity, Clock clock, StaffDirectory staff) {
        this.staff = staff;
        this.movementItems = movementItems;
        this.closedRows = closedRows;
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
        LocalDate today = LocalDate.now(clock.withZone(AssetMapper.VIETNAM));
        if (p.status() != null && !p.status().trim().equals(asset.getStatus())) {
            changeStatus(actor, asset, AssetStatus.parse(p.status()));
            changed.add("status");
        }
        // A retired machine keeps no holder and no contract, whatever else the same request carries.
        boolean retired = AssetStatus.RETIRED.wire().equals(asset.getStatus());
        applyShared(actor, asset, p.ownership(), retired ? null : p.ownerUserName(), retired ? null : p.ownerUserId(),
                retired ? null : p.contractId(), p.warrantyUntil(), p.cost(), p.depreciationMonths(), p.note(), changed);
        if (p.purchaseDate() != null && !p.purchaseDate().equals(asset.getPurchaseDate())) {
            requireFinanceForDates(actor, asset);
            asset.setPurchaseDate(p.purchaseDate());
            changed.add("purchaseDate");
        }
        if (p.acceptanceDate() != null && !p.acceptanceDate().equals(asset.getAcceptanceDate())) {
            requireFinanceForDates(actor, asset);
            asset.setAcceptanceDate(p.acceptanceDate());
            changed.add("acceptanceDate");
        }
        clear(actor, asset, p.clear(), changed);
        Books.syncDisposal(asset, today);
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
        requireNoOpenMovement(actor, asset);
        if (closedRows.existsByTenantIdAndAssetId(actor.tenantId(), asset.getId())) {
            throw AmsException.conflict("AMS_ASSET_IN_CLOSED_PERIOD",
                    "Tài sản đã có trong kỳ khấu hao đã chốt, hãy thanh lý thay vì xoá");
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
        LocalDate today = LocalDate.now(clock.withZone(AssetMapper.VIETNAM));
        for (AmsAsset asset : found.values()) {
            changed.clear();
            applyShared(actor, asset, c.ownership(), c.ownerUserName(), c.ownerUserId(), c.contractId(), c.warrantyUntil(), c.cost(),
                    c.depreciationMonths(), c.note(), changed);
            Books.syncDisposal(asset, today);
        }
        if (changed.isEmpty()) throw AmsException.invalid("Không có thay đổi nào");
        assets.saveAll(found.values());
        recorder.recordAll(actor, found.values(), EventKind.EDITED, "Sửa hàng loạt: " + String.join(", ", changed), null);
        activity.record(actor, "asset.bulk", "asset", "bulk", "Sửa hàng loạt " + found.size() + " tài sản: " + String.join(", ", changed));
    }

    /** Fields editable one by one and in bulk. Money fields need ams.cost.edit (or the older ams.finance). */
    private void applyShared(Actor actor, AmsAsset asset, String ownership, String ownerUserName, String ownerUserId,
            String contractId, LocalDate warrantyUntil, Long cost, Integer depreciationMonths, String note, List<String> changed) {
        if (ownership != null) {
            asset.setOwnership(AssetOwnership.parse(ownership).wire());
            changed.add("ownership");
        }
        // A staff account wins over a typed name; a typed name alone drops the link to an account.
        if (blankToNull(ownerUserId) != null) {
            StaffRef holder = staff.require(actor, ownerUserId.trim());
            StaffDirectory.hold(asset, holder.id(), holder.fullName());
            changed.add("ownerUserName");
        } else if (ownerUserName != null) {
            StaffDirectory.hold(asset, null, blankToNull(limit(ownerUserName, 255, "Người giữ")));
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

    /**
     * Status by hand. Location belongs to movements, so an asset standing at a school or lent out cannot be put back
     * in stock here, and nothing becomes deployed or lent here except a lost or repaired machine returning to the
     * school it is still booked at. Lost frees the seat; retired also leaves the school and its contract.
     */
    private void changeStatus(Actor actor, AmsAsset asset, AssetStatus target) {
        requireNoOpenMovement(actor, asset);
        String current = asset.getStatus();
        boolean placed = asset.getSchoolId() != null;
        boolean allowed = switch (target) {
            case LENT -> false;
            case DEPLOYED -> placed && (AssetStatus.IN_REPAIR.wire().equals(current) || Books.gone(current));
            case IN_STOCK -> !placed && !AssetStatus.LENT.wire().equals(current);
            case IN_REPAIR -> !Books.gone(current) && !AssetStatus.LENT.wire().equals(current);
            case LOST, RETIRED -> true;
        };
        if (!allowed) {
            throw AmsException.conflict("AMS_USE_MOVEMENT", target == AssetStatus.IN_REPAIR
                    ? "Máy đang cho mượn, đã mất hoặc đã thanh lý thì không chuyển sang đang sửa được"
                    : "Máy đang ở trường hoặc đang cho mượn: hãy lập phiếu bàn giao, thu hồi để đổi trạng thái này");
        }
        asset.setStatus(target.wire());
        if (target == AssetStatus.LOST || target == AssetStatus.RETIRED) asset.setSeatNo(null);
        if (target == AssetStatus.RETIRED) {
            asset.setSchoolId(null);
            asset.setRoomId(null);
            asset.setContractId(null);
            StaffDirectory.hold(asset, null, null);
        }
    }

    private void requireNoOpenMovement(Actor actor, AmsAsset asset) {
        if (!movementItems.findAssetIdsInOpenMovements(actor.tenantId(), List.of(asset.getId())).isEmpty()) {
            throw AmsException.conflict("AMS_ASSET_IN_MOVEMENT", "Tài sản đang nằm trong một phiếu chưa hoàn tất");
        }
    }

    /** The two dates drive depreciation, so on a costed asset they are money fields. */
    /** Empties the fields a request names on purpose; a field merely left out never reaches here. */
    private static void clear(Actor actor, AmsAsset asset, List<String> fields, List<String> changed) {
        if (fields == null) return;
        for (String field : fields) {
            switch (field) {
                case "warrantyUntil" -> asset.setWarrantyUntil(null);
                case "purchaseDate" -> {
                    requireFinanceForDates(actor, asset);
                    asset.setPurchaseDate(null);
                }
                case "acceptanceDate" -> {
                    requireFinanceForDates(actor, asset);
                    asset.setAcceptanceDate(null);
                }
                case "depreciationMonths" -> {
                    requireFinance(actor);
                    asset.setDepreciationMonths(null);
                }
                case "cost" -> {
                    requireFinance(actor);
                    asset.setCost(null);
                }
                default -> throw AmsException.invalid("Không xoá trống được trường " + field);
            }
            changed.add(field);
        }
    }

    private static void requireFinanceForDates(Actor actor, AmsAsset asset) {
        if (asset.getCost() != null) requireFinance(actor);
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
