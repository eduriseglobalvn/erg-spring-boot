package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.AccessoryInput;
import com.erg.ergspringboot.ams.AmsViews.Asset;
import com.erg.ergspringboot.ams.AmsViews.AssetFromLabel;
import com.erg.ergspringboot.ams.AmsViews.BlankLabelBatch;
import com.erg.ergspringboot.ams.AmsViews.CreateBlankLabels;
import com.erg.ergspringboot.ams.AmsViews.LabelLookup;
import com.erg.ergspringboot.ams.AssetOwnership;
import com.erg.ergspringboot.ams.AssetStatus;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.LabelState;
import com.erg.ergspringboot.ams.persistence.AmsAccessory;
import com.erg.ergspringboot.ams.persistence.AmsAccessoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsLabel;
import com.erg.ergspringboot.ams.persistence.AmsLabelRepository;
import com.erg.ergspringboot.ams.persistence.AmsRoom;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Blank QR labels printed ahead of time and stuck on machines already in use. A phone scan of a blank label creates
 * the asset (no price: that stays with finance); a scan of a linked label shows the asset.
 */
@Service
public class BlankLabelService {

    static final int MAX_ACCESSORIES = 8;
    private static final Set<String> ACCESSORY_KINDS = Set.of("monitor", "keyboard", "mouse", "other");
    private static final Set<AssetStatus> STATUSES = Set.of(AssetStatus.DEPLOYED, AssetStatus.IN_REPAIR, AssetStatus.IN_STOCK);

    private final AmsLabelRepository labels;
    private final AmsAssetRepository assets;
    private final AmsAccessoryRepository accessories;
    private final AmsCategoryRepository categories;
    private final EducationUnitRepository schools;
    private final OnboardService onboarding;
    private final AssetMapper mapper;
    private final CodeGenerator codes;
    private final EventRecorder recorder;
    private final ActivityLog activity;
    private final Clock clock;

    BlankLabelService(AmsLabelRepository labels, AmsAssetRepository assets, AmsAccessoryRepository accessories,
            AmsCategoryRepository categories, EducationUnitRepository schools, OnboardService onboarding,
            AssetMapper mapper, CodeGenerator codes, EventRecorder recorder, ActivityLog activity, Clock clock) {
        this.labels = labels;
        this.assets = assets;
        this.accessories = accessories;
        this.categories = categories;
        this.schools = schools;
        this.onboarding = onboarding;
        this.mapper = mapper;
        this.codes = codes;
        this.recorder = recorder;
        this.activity = activity;
        this.clock = clock;
    }

    @Transactional
    public BlankLabelBatch print(Actor actor, CreateBlankLabels command) {
        int count = command == null ? 0 : command.count();
        if (count < 1 || count > LabelService.MAX_LABELS) {
            throw AmsException.invalid("Số tem phải từ 1 đến " + LabelService.MAX_LABELS);
        }
        String batch = codes.yearly(actor.tenantId(), "label", "TT", OffsetDateTime.now(clock).getYear());
        List<AmsLabel> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            AmsLabel label = new AmsLabel();
            label.setTenantId(actor.tenantId());
            label.setToken(QrTokens.next());
            label.setBatchCode(batch);
            label.setCreatedBy(actor.userId());
            rows.add(label);
        }
        labels.saveAll(rows);
        activity.record(actor, "label.blank", "label_batch", batch, "In " + count + " tem trắng (" + batch + ")");
        return new BlankLabelBatch(batch, rows.stream().map(AmsLabel::getToken).toList());
    }

    @Transactional(readOnly = true)
    public LabelLookup lookup(Actor actor, String token) {
        var label = labels.findByTokenAndTenantId(token, actor.tenantId());
        if (label.isPresent() && label.get().getAssetId() == null) return new LabelLookup("blank", null, null);
        Stream<AmsAsset> owner = label.isPresent()
                ? assets.findByIdAndTenantId(label.get().getAssetId(), actor.tenantId()).stream()
                : assets.findByTenantIdAndQrToken(actor.tenantId(), token).stream();
        return owner.findFirst().map(a -> new LabelLookup("linked", a.getId(), a.getCode()))
                .orElseGet(() -> new LabelLookup("unknown", null, null));
    }

    @Transactional
    public Asset createAsset(Actor actor, String token, AssetFromLabel c) {
        AmsLabel label = labels.lockByTokenAndTenantId(token, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_LABEL_UNKNOWN", "Tem không tồn tại"));
        if (label.getAssetId() != null) throw AmsException.conflict("AMS_LABEL_LINKED", "Tem này đã gắn với một máy");
        if (c == null || c.model() == null || c.model().isBlank() || c.model().trim().length() > 255
                || c.categoryId() == null || c.schoolId() == null) {
            throw AmsException.invalid("Cần model, loại thiết bị và trường");
        }
        AmsCategory category = categories.findByTenantIdOrderByCodeAsc(actor.tenantId()).stream()
                .filter(x -> x.getId().equals(c.categoryId())).findFirst()
                .orElseThrow(() -> AmsException.invalid("Loại thiết bị không hợp lệ"));
        EducationUnit school = schools.findByIdAndTenantId(c.schoolId(), actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_SCHOOL_NOT_FOUND", "Không tìm thấy trường"));
        AmsRoom room = onboarding.resolveRoom(actor, school, c.roomId());
        OnboardService.checkSeatInRoom(room, c.seatNo());
        AssetStatus status = c.status() == null || c.status().isBlank() ? AssetStatus.DEPLOYED : AssetStatus.parse(c.status());
        if (!STATUSES.contains(status)) throw AmsException.invalid("Trạng thái không hợp lệ: " + c.status());
        String serial = AssetService.blankToNull(AssetService.limit(c.serial(), 128, "Serial"));
        List<AccessoryInput> extras = c.accessories() == null ? List.of() : c.accessories();
        if (extras.size() > MAX_ACCESSORIES) throw AmsException.invalid("Tối đa " + MAX_ACCESSORIES + " phụ kiện");
        for (AccessoryInput x : extras) {
            if (x == null || x.kind() == null || !ACCESSORY_KINDS.contains(x.kind())) {
                throw AmsException.invalid("Loại phụ kiện không hợp lệ");
            }
            AssetService.limit(x.serial(), 128, "Serial phụ kiện");
        }
        if (serial != null) {
            assets.findByTenantIdAndSerialIgnoreCase(actor.tenantId(), serial).ifPresent(o -> {
                throw AmsException.conflict("AMS_SERIAL_DUPLICATE", "Serial " + serial + " đã gắn với tài sản " + o.getCode());
            });
        }
        if (c.seatNo() != null && assets.findByTenantIdAndRoomId(actor.tenantId(), room.getId()).stream()
                .map(AmsAsset::getSeatNo).filter(Objects::nonNull).anyMatch(c.seatNo()::equals)) {
            throw AmsException.conflict("AMS_SEAT_TAKEN", "Chỗ ngồi " + c.seatNo() + " đã có máy");
        }

        AmsAsset asset = new AmsAsset();
        asset.setTenantId(actor.tenantId());
        asset.setCode(codes.assetCodes(actor.tenantId(), category.getCode(), 1).get(0));
        asset.setQrToken(token);
        asset.setCategoryId(category.getId());
        asset.setModel(c.model().trim());
        asset.setSerial(serial);
        asset.setStatus(status.wire());
        asset.setOwnership(AssetOwnership.UNASSIGNED.wire());
        asset.setSchoolId(school.getId());
        asset.setRoomId(room == null ? null : room.getId());
        asset.setSeatNo(c.seatNo());
        asset.setLabelState(LabelState.PAIRED.wire());
        asset.setCreatedBy(actor.userId());
        assets.save(asset);

        label.setAssetId(asset.getId());
        label.setLinkedAt(Instant.now(clock));
        label.setLinkedBy(actor.userId());
        labels.save(label);
        accessories.saveAll(extras.stream().map(x -> {
            AmsAccessory a = new AmsAccessory();
            a.setTenantId(actor.tenantId());
            a.setAssetId(asset.getId());
            a.setKind(x.kind());
            a.setSerial(AssetService.blankToNull(x.serial()));
            return a;
        }).toList());
        recorder.record(actor, asset, EventKind.CREATED, "Nhập từ tem tại " + school.getName(), null);
        activity.record(actor, "asset.from_label", "asset", asset.getId(), "Nhập " + asset.getCode() + " từ tem tại " + school.getName());
        return mapper.view(asset, actor);
    }
}
