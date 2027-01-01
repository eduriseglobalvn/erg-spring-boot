package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsViews.AssetEvent;
import com.erg.ergspringboot.ams.AmsViews.Category;
import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.CategoryInput;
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
    private final ActivityLog activity;
    private final Clock clock;

    OverviewService(AmsCategoryRepository categories, AmsAssetRepository assets, AmsAssetEventRepository events,
            AmsIncidentRepository incidents, EducationUnitRepository schools, ActivityLog activity, Clock clock) {
        this.activity = activity;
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

    /** A new kind of equipment. The code becomes part of every asset code of the kind, so it never changes later. */
    @Transactional
    public Category createCategory(Actor actor, CategoryInput in) {
        if (in == null || in.code() == null || in.name() == null || in.name().isBlank() || in.depreciationMonths() == null) {
            throw AmsException.invalid("Cần mã, tên và số tháng khấu hao");
        }
        String code = in.code().trim().toUpperCase(java.util.Locale.ROOT);
        if (!code.matches("[A-Z0-9]{2,8}")) throw AmsException.invalid("Mã loại gồm 2 đến 8 chữ cái hoặc số, không dấu");
        List<AmsCategory> existing = categories.findByTenantIdOrderByCodeAsc(actor.tenantId());
        if (existing.isEmpty()) {
            categories(actor);
            existing = categories.findByTenantIdOrderByCodeAsc(actor.tenantId());
        }
        if (existing.stream().anyMatch(c -> c.getCode().equalsIgnoreCase(code))) {
            throw AmsException.conflict("AMS_CATEGORY_DUPLICATE", "Đã có loại thiết bị mã " + code);
        }
        AmsCategory category = new AmsCategory();
        category.setTenantId(actor.tenantId());
        category.setCode(code);
        category.setName(AssetService.limit(in.name(), 255, "Tên loại"));
        category.setUsefulLifeMonths(life(in.depreciationMonths()));
        categories.save(category);
        activity.record(actor, "category.create", "category", category.getId(), "Thêm loại thiết bị " + code);
        return view(category);
    }

    /** Name and useful life. A new life applies to open depreciation periods; closed ones keep their figures. */
    @Transactional
    public Category patchCategory(Actor actor, String id, CategoryInput in) {
        AmsCategory category = categories.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_CATEGORY_NOT_FOUND", "Không tìm thấy loại thiết bị"));
        if (in.code() != null && !in.code().trim().equalsIgnoreCase(category.getCode())) {
            throw AmsException.invalid("Không đổi mã loại sau khi tạo");
        }
        if (in.name() != null) {
            if (in.name().isBlank()) throw AmsException.invalid("Tên loại không được để trống");
            category.setName(AssetService.limit(in.name(), 255, "Tên loại"));
        }
        if (in.depreciationMonths() != null) category.setUsefulLifeMonths(life(in.depreciationMonths()));
        categories.save(category);
        activity.record(actor, "category.update", "category", id, "Sửa loại thiết bị " + category.getCode());
        return view(category);
    }

    private static int life(int months) {
        if (months < 1 || months > 240) throw AmsException.invalid("Số tháng khấu hao từ 1 đến 240");
        return months;
    }

    private static Category view(AmsCategory c) {
        return new Category(c.getId(), c.getCode(), c.getName(), c.getUsefulLifeMonths());
    }

    /**
     * Book value sums every costed asset in memory (a few thousand rows at most per tenant).
     */
    @Transactional(readOnly = true)
    public Dashboard dashboard(Actor actor) {
        String tenant = actor.tenantId();
        Long bookValue = null;
        Long cost = null;
        if (actor.totals()) {
            Map<String, AmsCategory> cats = categories.findByTenantIdOrderByCodeAsc(tenant).stream()
                    .collect(Collectors.toMap(AmsCategory::getId, c -> c));
            YearMonth now = YearMonth.now(clock.withZone(AssetMapper.VIETNAM));
            bookValue = 0L;
            cost = 0L;
            for (AmsAsset a : assets.findByTenantIdAndCostIsNotNull(tenant)) {
                if (!Books.owned(a)) continue;
                bookValue += Books.bookValue(a, cats.get(a.getCategoryId()), now);
                cost += a.getCost();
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
                bookValue, incidents.countByTenantIdAndStatusNot(tenant, "resolved"), assets.countOnboardedSchools(tenant), schoolsTotal, recent, cost);
    }
}
