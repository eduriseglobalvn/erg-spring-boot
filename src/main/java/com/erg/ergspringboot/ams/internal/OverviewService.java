package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsViews.AssetEvent;
import com.erg.ergspringboot.ams.AmsViews.Category;
import com.erg.ergspringboot.ams.AmsViews.Dashboard;
import com.erg.ergspringboot.ams.AssetStatus;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetEventRepository;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsIncidentRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Categories (default set created on first read) and the dashboard numbers. */
@Service
public class OverviewService {

    /** code, name, useful life in months. */
    private static final List<Object[]> DEFAULT_CATEGORIES = List.of(
            new Object[] {"PC", "Máy tính để bàn", 36}, new Object[] {"MH", "Màn hình", 36},
            new Object[] {"LT", "Laptop", 36}, new Object[] {"MC", "Máy chiếu", 48},
            new Object[] {"SW", "Switch mạng", 60}, new Object[] {"RT", "Router / Wi-Fi", 60});

    private final AmsCategoryRepository categories;
    private final AmsAssetRepository assets;
    private final AmsAssetEventRepository events;
    private final AmsIncidentRepository incidents;
    private final EducationUnitRepository schools;
    private final Clock clock;

    OverviewService(AmsCategoryRepository categories, AmsAssetRepository assets, AmsAssetEventRepository events,
            AmsIncidentRepository incidents, EducationUnitRepository schools, Clock clock) {
        this.categories = categories;
        this.assets = assets;
        this.events = events;
        this.incidents = incidents;
        this.schools = schools;
        this.clock = clock;
    }

    @Transactional
    public List<Category> categories(Actor actor) {
        List<AmsCategory> list = categories.findByTenantIdOrderByCodeAsc(actor.tenantId());
        if (list.isEmpty()) {
            for (Object[] d : DEFAULT_CATEGORIES) {
                categories.seed(IdGenerator.newId(), actor.tenantId(), (String) d[0], (String) d[1], (Integer) d[2]);
            }
            list = categories.findByTenantIdOrderByCodeAsc(actor.tenantId());
        }
        return list.stream().map(c -> new Category(c.getId(), c.getCode(), c.getName(), c.getUsefulLifeMonths())).toList();
    }

    /**
     * Book value sums every costed asset in memory (a few thousand rows at most per tenant).
     */
    @Transactional(readOnly = true)
    public Dashboard dashboard(Actor actor) {
        String tenant = actor.tenantId();
        Long bookValue = null;
        if (actor.totals()) {
            Map<String, AmsCategory> cats = categories.findByTenantIdOrderByCodeAsc(tenant).stream()
                    .collect(Collectors.toMap(AmsCategory::getId, c -> c));
            YearMonth now = YearMonth.now(clock.withZone(AssetMapper.VIETNAM));
            bookValue = 0L;
            for (AmsAsset a : assets.findByTenantIdAndCostIsNotNull(tenant)) {
                bookValue += AssetMapper.bookValue(a, cats.get(a.getCategoryId()), now);
            }
        }
        long schoolsTotal = schools.findByTenantIdOrderByNameAsc(tenant).stream()
                .filter(s -> "school".equalsIgnoreCase(s.getType())).count();
        List<AssetEvent> recent = !actor.rights().assetRead() ? List.of() : events.findTop5ByTenantIdOrderByAtDescCreatedAtDesc(tenant).stream()
                .map(e -> new AssetEvent(e.getId(), e.getAssetId(), e.getAt(), e.getKind(), e.getTitle(),
                        e.getActorName(), e.getRefCode())).toList();
        return new Dashboard(assets.countByTenantId(tenant),
                assets.countByTenantIdAndStatus(tenant, AssetStatus.DEPLOYED.wire()),
                assets.countByTenantIdAndStatus(tenant, AssetStatus.IN_STOCK.wire()),
                assets.countByTenantIdAndStatus(tenant, AssetStatus.IN_REPAIR.wire()),
                bookValue, incidents.countByTenantIdAndStatusNot(tenant, "resolved"), assets.countOnboardedSchools(tenant), schoolsTotal, recent);
    }
}
