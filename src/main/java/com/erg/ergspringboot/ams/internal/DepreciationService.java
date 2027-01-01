package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.DepreciationReport;
import com.erg.ergspringboot.ams.AmsViews.DepreciationRow;
import com.erg.ergspringboot.ams.AmsViews.DepreciationSummary;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsDepreciationPeriod;
import com.erg.ergspringboot.ams.persistence.AmsDepreciationPeriodRepository;
import com.erg.ergspringboot.ams.persistence.AmsDepreciationRow;
import com.erg.ergspringboot.ams.persistence.AmsDepreciationRowRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Monthly depreciation per asset. An open period is computed from the current assets every time it is read; closing
 * stores exactly what was computed, and a closed period is only ever read back, so later edits to an asset's cost or
 * dates cannot change a closed month. Assets start the month after their first handover (see {@link Depreciation})
 * and stop after the month they were lost, retired or sold (see {@link Books}).
 */
@Service
public class DepreciationService {

    private final AmsAssetRepository assets;
    private final AmsCategoryRepository categories;
    private final AmsDepreciationPeriodRepository periods;
    private final AmsDepreciationRowRepository storedRows;
    private final EducationUnitRepository schools;
    private final EventRecorder recorder;
    private final ActivityLog activity;
    private final Clock clock;

    DepreciationService(AmsAssetRepository assets, AmsCategoryRepository categories,
            AmsDepreciationPeriodRepository periods, AmsDepreciationRowRepository storedRows,
            EducationUnitRepository schools, EventRecorder recorder, ActivityLog activity, Clock clock) {
        this.assets = assets;
        this.categories = categories;
        this.periods = periods;
        this.storedRows = storedRows;
        this.schools = schools;
        this.recorder = recorder;
        this.activity = activity;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DepreciationReport report(Actor actor, String period) {
        YearMonth month = parse(period);
        var closed = periods.findByTenantIdAndPeriod(actor.tenantId(), month.toString());
        if (closed.isPresent()) return stored(actor, closed.get());
        return computed(actor, month).report();
    }

    /** Closing a period that is already closed answers the stored figures (a resend). */
    @Transactional
    public DepreciationReport close(Actor actor, String period) {
        YearMonth month = parse(period);
        var existing = periods.findByTenantIdAndPeriod(actor.tenantId(), month.toString());
        if (existing.isPresent()) return stored(actor, existing.get());
        Computed c = computed(actor, month);
        DepreciationSummary s = c.report().summary();
        AmsDepreciationPeriod header = new AmsDepreciationPeriod();
        header.setTenantId(actor.tenantId());
        header.setPeriod(month.toString());
        header.setTotalCost(s.totalCost());
        header.setAccumulated(s.accumulated());
        header.setBookValue(s.bookValue());
        header.setThisMonth(s.thisMonth());
        header.setClosedBy(actor.userId());
        header.setClosedAt(OffsetDateTime.now(clock));
        periods.save(header);
        storedRows.saveAll(c.report().rows().stream().map(r -> {
            AmsDepreciationRow row = new AmsDepreciationRow();
            row.setTenantId(actor.tenantId());
            row.setPeriodId(header.getId());
            row.setAssetId(r.assetId());
            row.setAssetCode(r.assetCode());
            row.setCategoryName(r.categoryName());
            row.setSchoolName(r.schoolName());
            row.setCost(r.cost());
            row.setMonthly(r.monthly());
            row.setAccumulated(r.accumulated());
            row.setBookValue(r.bookValue());
            return row;
        }).toList());
        if (!c.charged().isEmpty()) {
            recorder.recordAll(actor, c.charged(), EventKind.DEPRECIATED, "Khấu hao kỳ " + month, null);
        }
        activity.record(actor, "depreciation.close", "depreciation", month.toString(), "Chốt kỳ khấu hao " + month);
        return new DepreciationReport(new DepreciationSummary(month.toString(), true, s.totalCost(), s.accumulated(),
                s.bookValue(), s.thisMonth()), c.report().rows());
    }

    private record Computed(DepreciationReport report, List<AmsAsset> charged) {}

    private Computed computed(Actor actor, YearMonth month) {
        Map<String, AmsCategory> cats = categories.findByTenantIdOrderByCodeAsc(actor.tenantId()).stream()
                .collect(Collectors.toMap(AmsCategory::getId, Function.identity()));
        Map<String, String> schoolNames = new HashMap<>();
        schools.findByTenantIdOrderByNameAsc(actor.tenantId()).forEach(s -> schoolNames.put(s.getId(), s.getName()));
        List<DepreciationRow> rows = new ArrayList<>();
        List<AmsAsset> charged = new ArrayList<>();
        long totalCost = 0;
        long accumulatedSum = 0;
        long thisMonth = 0;
        for (AmsAsset a : assets.findByTenantIdAndCostIsNotNull(actor.tenantId())) {
            AmsCategory cat = cats.get(a.getCategoryId());
            int life = Books.life(a, cat);
            YearMonth start = Depreciation.startMonth(a.getAcceptanceDate(), a.getPurchaseDate());
            if (start == null || start.isAfter(month)) continue;
            // Lost, retired or sold: on the report through the month it went, gone from the books after.
            if (!Books.owned(a) && (a.getDisposedOn() == null || YearMonth.from(a.getDisposedOn()).isBefore(month))) continue;
            long accumulated = Depreciation.accumulated(a.getCost(), life, start, month);
            long charge = accumulated - Depreciation.accumulated(a.getCost(), life, start, month.minusMonths(1));
            rows.add(new DepreciationRow(a.getId(), a.getCode(), cat == null ? null : cat.getName(), a.getCost(),
                    Depreciation.monthly(a.getCost(), life), accumulated, a.getCost() - accumulated,
                    schoolNames.get(a.getSchoolId())));
            totalCost += a.getCost();
            accumulatedSum += accumulated;
            thisMonth += charge;
            if (charge > 0) charged.add(a);
        }
        rows.sort(java.util.Comparator.comparing(DepreciationRow::assetCode));
        return new Computed(new DepreciationReport(new DepreciationSummary(month.toString(), false, totalCost,
                accumulatedSum, totalCost - accumulatedSum, thisMonth), rows), charged);
    }

    private DepreciationReport stored(Actor actor, AmsDepreciationPeriod p) {
        List<DepreciationRow> rows = storedRows.findByTenantIdAndPeriodIdOrderByAssetCodeAsc(actor.tenantId(), p.getId())
                .stream().map(r -> new DepreciationRow(r.getAssetId(), r.getAssetCode(), r.getCategoryName(), r.getCost(),
                        r.getMonthly(), r.getAccumulated(), r.getBookValue(), r.getSchoolName())).toList();
        return new DepreciationReport(new DepreciationSummary(p.getPeriod(), true, p.getTotalCost(), p.getAccumulated(),
                p.getBookValue(), p.getThisMonth()), rows);
    }

    /** yyyy-MM, not later than the current month in Vietnam. */
    private YearMonth parse(String period) {
        try {
            YearMonth month = YearMonth.parse(period);
            if (month.isAfter(YearMonth.now(clock.withZone(AssetMapper.VIETNAM)))) {
                throw AmsException.invalid("Chưa đến kỳ " + period);
            }
            return month;
        } catch (DateTimeParseException | NullPointerException bad) {
            throw AmsException.invalid("Kỳ khấu hao phải có dạng yyyy-MM");
        }
    }
}
