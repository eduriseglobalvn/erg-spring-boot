package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.CreateLot;
import com.erg.ergspringboot.ams.AmsViews.Lot;
import com.erg.ergspringboot.ams.AmsViews.LotLine;
import com.erg.ergspringboot.ams.AssetOwnership;
import com.erg.ergspringboot.ams.AssetStatus;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.LabelState;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsLot;
import com.erg.ergspringboot.ams.persistence.AmsLotLine;
import com.erg.ergspringboot.ams.persistence.AmsLotLineRepository;
import com.erg.ergspringboot.ams.persistence.AmsLotRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purchase lots. Creating a lot books every unit into stock as its own asset (code, QR token, warranty end), so the
 * lot is the origin of the assets and the printed labels follow from it.
 */
@Service
public class LotService {

    static final int MAX_LINES = 20;
    static final int MAX_UNITS = 1000;

    private final AmsLotRepository lots;
    private final AmsLotLineRepository lines;
    private final AmsAssetRepository assets;
    private final AmsCategoryRepository categories;
    private final CodeGenerator codes;
    private final EventRecorder recorder;
    private final ActivityLog activity;

    LotService(AmsLotRepository lots, AmsLotLineRepository lines, AmsAssetRepository assets,
            AmsCategoryRepository categories, CodeGenerator codes, EventRecorder recorder, ActivityLog activity) {
        this.lots = lots;
        this.lines = lines;
        this.assets = assets;
        this.categories = categories;
        this.codes = codes;
        this.recorder = recorder;
        this.activity = activity;
    }

    @Transactional(readOnly = true)
    public List<Lot> list(Actor actor) {
        List<AmsLot> all = lots.findByTenantIdOrderByPurchaseDateDescCodeDesc(actor.tenantId());
        Map<String, List<AmsLotLine>> byLot = linesOf(actor, all);
        return all.stream().map(l -> view(l, byLot.getOrDefault(l.getId(), List.of()), actor)).toList();
    }

    @Transactional(readOnly = true)
    public Lot get(Actor actor, String id) {
        AmsLot lot = lots.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_LOT_NOT_FOUND", "Không tìm thấy lô mua"));
        return view(lot, linesOf(actor, List.of(lot)).getOrDefault(lot.getId(), List.of()), actor);
    }

    /** Same supplier and invoice with the same lines answers the lot that exists (a resend); other lines are a 409. */
    @Transactional
    public Lot create(Actor actor, CreateLot command) {
        validate(actor, command);
        String supplier = command.supplier().trim();
        String invoiceNo = command.invoiceNo().trim();
        Optional<AmsLot> existing = lots.findByTenantIdAndSupplierIgnoreCaseAndInvoiceNoIgnoreCase(
                actor.tenantId(), supplier, invoiceNo);
        if (existing.isPresent()) {
            Lot current = get(actor, existing.get().getId());
            if (sameLines(current.lines(), command.lines())) return current;
            throw AmsException.conflict("AMS_LOT_DUPLICATE_INVOICE", "Hoá đơn này đã nhập với nội dung khác");
        }
        Map<String, AmsCategory> cats = categories.findByTenantIdOrderByCodeAsc(actor.tenantId()).stream()
                .collect(Collectors.toMap(AmsCategory::getId, Function.identity()));
        for (LotLine line : command.lines()) {
            if (!cats.containsKey(line.categoryId())) throw AmsException.invalid("Loại thiết bị không tồn tại");
        }

        AmsLot lot = new AmsLot();
        lot.setTenantId(actor.tenantId());
        lot.setCode(codes.yearly(actor.tenantId(), "lot", "PN", command.purchaseDate().getYear()));
        lot.setSupplier(supplier);
        lot.setInvoiceNo(invoiceNo);
        lot.setPurchaseDate(command.purchaseDate());
        lot.setCreatedBy(actor.userId());
        lots.save(lot);

        List<AmsLotLine> saved = new ArrayList<>();
        List<AmsAsset> created = new ArrayList<>();
        int lineNo = 1;
        for (LotLine in : command.lines()) {
            AmsLotLine line = new AmsLotLine();
            line.setTenantId(actor.tenantId());
            line.setLotId(lot.getId());
            line.setLineNo(lineNo++);
            line.setCategoryId(in.categoryId());
            line.setModel(in.model().trim());
            line.setQuantity(in.quantity());
            line.setUnitCost(in.unitCost());
            line.setWarrantyMonths(in.warrantyMonths() == null ? 0 : in.warrantyMonths());
            saved.add(line);
            AmsCategory category = cats.get(in.categoryId());
            List<String> assetCodes = codes.assetCodes(actor.tenantId(), category.getCode(), in.quantity());
            for (String code : assetCodes) created.add(newAsset(actor, lot, line, code));
        }
        lines.saveAll(saved);
        assets.saveAll(created);
        recorder.recordAll(actor, created, EventKind.CREATED, "Nhập kho từ lô " + lot.getCode(), lot.getCode());
        activity.record(actor, "lot.create", "lot", lot.getId(), "Nhập lô " + lot.getCode() + ", " + created.size() + " thiết bị");
        return view(lot, saved, actor);
    }

    private AmsAsset newAsset(Actor actor, AmsLot lot, AmsLotLine line, String code) {
        AmsAsset asset = new AmsAsset();
        asset.setTenantId(actor.tenantId());
        asset.setCode(code);
        asset.setQrToken(QrTokens.next());
        asset.setCategoryId(line.getCategoryId());
        asset.setModel(line.getModel());
        asset.setStatus(AssetStatus.IN_STOCK.wire());
        asset.setOwnership(AssetOwnership.UNASSIGNED.wire());
        asset.setLotId(lot.getId());
        asset.setPurchaseDate(lot.getPurchaseDate());
        asset.setCost(line.getUnitCost());
        asset.setLabelState(LabelState.NONE.wire());
        asset.setCreatedBy(actor.userId());
        if (line.getWarrantyMonths() > 0) asset.setWarrantyUntil(lot.getPurchaseDate().plusMonths(line.getWarrantyMonths()));
        return asset;
    }

    private void validate(Actor actor, CreateLot c) {
        if (c == null || blank(c.supplier()) || blank(c.invoiceNo()) || c.purchaseDate() == null
                || c.lines() == null || c.lines().isEmpty()) {
            throw AmsException.invalid("Cần nhà cung cấp, số hoá đơn, ngày mua và ít nhất một dòng");
        }
        if (c.supplier().trim().length() > 255 || c.invoiceNo().trim().length() > 64) {
            throw AmsException.invalid("Nhà cung cấp hoặc số hoá đơn quá dài");
        }
        if (c.lines().size() > MAX_LINES) throw AmsException.invalid("Tối đa " + MAX_LINES + " dòng mỗi lô");
        int units = 0;
        for (LotLine l : c.lines()) {
            if (l == null || blank(l.categoryId()) || blank(l.model()) || l.model().trim().length() > 255
                    || l.quantity() == null || l.quantity() < 1) {
                throw AmsException.invalid("Mỗi dòng cần loại, model và số lượng từ 1");
            }
            if (l.warrantyMonths() != null && (l.warrantyMonths() < 0 || l.warrantyMonths() > 240)) {
                throw AmsException.invalid("Bảo hành từ 0 đến 240 tháng");
            }
            if (l.unitCost() != null) {
                AssetService.requireFinance(actor);
                if (l.unitCost() < 0) throw AmsException.invalid("Đơn giá không được âm");
            }
            units += l.quantity();
        }
        if (units > MAX_UNITS) throw AmsException.invalid("Tối đa " + MAX_UNITS + " thiết bị mỗi lô");
    }

    private static boolean sameLines(List<LotLine> existing, List<LotLine> sent) {
        if (existing.size() != sent.size()) return false;
        for (int i = 0; i < sent.size(); i++) {
            LotLine a = existing.get(i);
            LotLine b = sent.get(i);
            if (!a.categoryId().equals(b.categoryId()) || !a.model().equalsIgnoreCase(b.model().trim())
                    || !a.quantity().equals(b.quantity()) || !Objects.equals(a.unitCost(), b.unitCost())
                    || !Objects.equals(a.warrantyMonths(), b.warrantyMonths())) {
                return false;
            }
        }
        return true;
    }

    private Map<String, List<AmsLotLine>> linesOf(Actor actor, List<AmsLot> from) {
        if (from.isEmpty()) return Map.of();
        return lines.findByTenantIdAndLotIdInOrderByLotIdAscLineNoAsc(actor.tenantId(),
                from.stream().map(AmsLot::getId).toList()).stream().collect(Collectors.groupingBy(AmsLotLine::getLotId));
    }

    private static Lot view(AmsLot lot, List<AmsLotLine> lotLines, Actor actor) {
        List<LotLine> views = lotLines.stream().map(l -> new LotLine(l.getCategoryId(), l.getModel(), l.getQuantity(),
                actor.costRead() ? l.getUnitCost() : null, l.getWarrantyMonths())).toList();
        Long total = null;
        if (actor.costRead() && lotLines.stream().allMatch(l -> l.getUnitCost() != null)) {
            total = lotLines.stream().mapToLong(l -> l.getUnitCost() * l.getQuantity()).sum();
        }
        return new Lot(lot.getId(), lot.getCode(), lot.getSupplier(), lot.getInvoiceNo(), lot.getPurchaseDate(),
                views.size(), total, views);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
