package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.CategoryInvestment;
import com.erg.ergspringboot.ams.AmsViews.Investment;
import com.erg.ergspringboot.ams.AmsViews.InvestmentLine;
import com.erg.ergspringboot.ams.AmsViews.SchoolInvestment;
import com.erg.ergspringboot.ams.AmsViews.YearInvestment;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsContract;
import com.erg.ergspringboot.ams.persistence.AmsContractRepository;
import com.erg.ergspringboot.ams.persistence.AmsIncident;
import com.erg.ergspringboot.ams.persistence.AmsIncidentRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Where the money stands: what was paid for the machines each school runs, how much of it is written down, what the
 * repairs cost and what the school's active contracts bring in every month. Sums only, so it needs the right to see
 * money totals, not single prices. One pass over the tenant's assets (a few thousand rows).
 */
@Service
public class InvestmentService {

    private final AmsAssetRepository assets;
    private final AmsCategoryRepository categories;
    private final AmsContractRepository contracts;
    private final AmsIncidentRepository incidents;
    private final EducationUnitRepository schools;
    private final Clock clock;

    InvestmentService(AmsAssetRepository assets, AmsCategoryRepository categories, AmsContractRepository contracts,
            AmsIncidentRepository incidents, EducationUnitRepository schools, Clock clock) {
        this.assets = assets;
        this.categories = categories;
        this.contracts = contracts;
        this.incidents = incidents;
        this.schools = schools;
        this.clock = clock;
    }

    /** Running sums of one group of assets. */
    private static final class Sum {
        long assetCount;
        long uncosted;
        long cost;
        long accumulated;
        long repairCost;

        void add(AmsAsset a, AmsCategory category, YearMonth now) {
            assetCount++;
            if (a.getCost() == null) {
                uncosted++;
                return;
            }
            cost += a.getCost();
            accumulated += Books.accumulated(a, category, now);
        }

        InvestmentLine line() {
            return new InvestmentLine(assetCount, uncosted, cost, accumulated, cost - accumulated, repairCost);
        }
    }

    @Transactional(readOnly = true)
    public Investment report(Actor actor) {
        if (!actor.totals()) {
            throw new AmsException(HttpStatus.FORBIDDEN, "AMS_FINANCE_REQUIRED", "Cần quyền xem số liệu tài chính");
        }
        String tenant = actor.tenantId();
        YearMonth now = YearMonth.now(clock.withZone(AssetMapper.VIETNAM));
        LocalDate today = LocalDate.now(clock.withZone(AssetMapper.VIETNAM));
        Map<String, AmsCategory> cats = categories.findByTenantIdOrderByCodeAsc(tenant).stream()
                .collect(Collectors.toMap(AmsCategory::getId, Function.identity()));

        Sum total = new Sum();
        Sum stock = new Sum();
        Sum disposed = new Sum();
        Map<String, Sum> bySchool = new HashMap<>();
        Map<String, Sum> byCategory = new HashMap<>();
        Map<Integer, long[]> byYear = new TreeMap<>();
        for (AmsAsset a : assets.findByTenantId(tenant)) {
            AmsCategory category = cats.get(a.getCategoryId());
            LocalDate bought = a.getPurchaseDate() != null ? a.getPurchaseDate() : a.getAcceptanceDate();
            if (a.getCost() != null && bought != null) {
                long[] year = byYear.computeIfAbsent(bought.getYear(), y -> new long[2]);
                year[0]++;
                year[1] += a.getCost();
            }
            if (!Books.owned(a)) {
                disposed.add(a, category, now);
                continue;
            }
            total.add(a, category, now);
            byCategory.computeIfAbsent(a.getCategoryId(), id -> new Sum()).add(a, category, now);
            if (a.getSchoolId() == null) stock.add(a, category, now);
            else bySchool.computeIfAbsent(a.getSchoolId(), id -> new Sum()).add(a, category, now);
        }
        for (AmsIncident i : incidents.findByTenantIdAndRepairCostIsNotNull(tenant)) {
            total.repairCost += i.getRepairCost();
            (i.getSchoolId() == null ? stock : bySchool.computeIfAbsent(i.getSchoolId(), id -> new Sum())).repairCost
                    += i.getRepairCost();
        }

        Map<String, Long> feeBySchool = new HashMap<>();
        Map<String, Integer> contractsBySchool = new HashMap<>();
        for (AmsContract c : contracts.findByTenantIdOrderByStartDateDescCodeDesc(tenant)) {
            if (!running(c, today)) continue;
            contractsBySchool.merge(c.getSchoolId(), 1, Integer::sum);
            if (c.getMonthlyFee() != null) feeBySchool.merge(c.getSchoolId(), c.getMonthlyFee(), Long::sum);
        }

        List<SchoolInvestment> schoolRows = new ArrayList<>();
        for (EducationUnit u : schools.findByTenantIdOrderByNameAsc(tenant)) {
            Sum sum = bySchool.get(u.getId());
            int contractCount = contractsBySchool.getOrDefault(u.getId(), 0);
            if (sum == null && contractCount == 0) continue;
            InvestmentLine line = (sum == null ? new Sum() : sum).line();
            long fee = feeBySchool.getOrDefault(u.getId(), 0L);
            schoolRows.add(new SchoolInvestment(u.getId(), u.getName(), line, fee, payback(line.cost(), fee), contractCount));
        }
        schoolRows.sort(Comparator.comparingLong((SchoolInvestment s) -> s.figures().cost()).reversed()
                .thenComparing(SchoolInvestment::schoolName));

        List<CategoryInvestment> categoryRows = byCategory.entrySet().stream().map(e -> {
            AmsCategory category = cats.get(e.getKey());
            return new CategoryInvestment(e.getKey(), category == null ? null : category.getName(), e.getValue().line());
        }).sorted(Comparator.comparingLong((CategoryInvestment c) -> c.figures().cost()).reversed()).toList();
        List<YearInvestment> years = byYear.entrySet().stream()
                .map(e -> new YearInvestment(e.getKey(), e.getValue()[0], e.getValue()[1])).toList();
        long monthlyFee = feeBySchool.values().stream().mapToLong(Long::longValue).sum();
        return new Investment(total.line(), stock.line(), disposed.line(), monthlyFee, schoolRows, categoryRows, years);
    }

    /** Active and inside its dates today. */
    static boolean running(AmsContract c, LocalDate today) {
        return "active".equals(c.getStatus()) && !c.getStartDate().isAfter(today)
                && (c.getEndDate() == null || !c.getEndDate().isBefore(today));
    }

    /** Months of fee needed to earn the cost back; null without a fee or a cost. */
    static Integer payback(long cost, long monthlyFee) {
        if (cost <= 0 || monthlyFee <= 0) return null;
        return (int) Math.min(Integer.MAX_VALUE, (cost + monthlyFee - 1) / monthlyFee);
    }
}
