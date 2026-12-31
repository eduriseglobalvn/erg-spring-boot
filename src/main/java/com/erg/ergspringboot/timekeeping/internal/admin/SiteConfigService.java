package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.school.SchoolAddressSync;
import com.erg.ergspringboot.school.SchoolLocationException;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteConfig;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.schedule.SchoolSetupCache;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSite;
import com.erg.ergspringboot.timekeeping.persistence.TkSiteRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A04 punch sites. Rows are read with the caller's tenant, school ids are checked against it, every write is audited
 * (before/after), and a site already used by punches is deactivated instead of deleted.
 */
@Service
public class SiteConfigService {

    private final TkSiteRepository sites;
    private final TkPunchRepository punches;
    private final TkSchoolPunchRepository schoolPunches;
    private final AdminSupport support;
    private final SchoolSetupCache setups;
    private final SchoolAddressSync schoolSync;

    SiteConfigService(TkSiteRepository sites, TkPunchRepository punches, TkSchoolPunchRepository schoolPunches,
            AdminSupport support, SchoolSetupCache setups, SchoolAddressSync schoolSync) {
        this.sites = sites;
        this.punches = punches;
        this.schoolPunches = schoolPunches;
        this.support = support;
        this.setups = setups;
        this.schoolSync = schoolSync;
    }

    @Transactional(readOnly = true)
    public List<SiteConfig> sites(String tenantId, String schoolId) {
        return sites(tenantId, SchoolScope.TENANT, schoolId);
    }

    @Transactional(readOnly = true)
    public List<SiteConfig> sites(String tenantId, SchoolScope scope, String schoolId) {
        List<TkSite> rows = schoolId == null
                ? sites.findByTenantIdOrderByNameAsc(tenantId).stream().filter(s -> scope.allows(s.getSchoolId())).toList()
                : sites.findByTenantIdAndSchoolIdOrderByNameAsc(tenantId,
                        support.requireSchool(tenantId, scope, schoolId).getId());
        Set<String> mains = rows.stream().collect(Collectors.groupingBy(TkSite::getSchoolId)).values().stream()
                .flatMap(of -> mainOf(of).stream()).map(TkSite::getId).collect(Collectors.toSet());
        return rows.stream().map(row -> site(row, mains.contains(row.getId()))).toList();
    }

    @Transactional
    public SiteConfig saveSite(String tenantId, String actorId, String id, SiteCommand c) {
        return saveSite(tenantId, SchoolScope.TENANT, actorId, id, c);
    }

    @Transactional
    public SiteConfig saveSite(String tenantId, SchoolScope scope, String actorId, String id, SiteCommand c) {
        if (c == null) throw AdminSupport.bad("BODY_REQUIRED", "Thiếu dữ liệu");
        String from = id == null ? null : sites.findByIdAndTenantId(id, tenantId).map(TkSite::getSchoolId).orElse(null);
        Map<String, MainSeen> before = new HashMap<>();
        Stream.of(from, c.schoolId()).filter(Objects::nonNull).distinct().forEach(school -> before.put(school, seen(tenantId, school)));
        SiteConfig saved = write(tenantId, scope, actorId, id, c);
        before.forEach((school, main) -> tellSchool(tenantId, school, actorId, main, saved.id()));
        return saved;
    }

    /** The school's main location: the oldest one switched on. The one place that says which it is. */
    static Optional<TkSite> mainOf(Collection<TkSite> ofOneSchool) {
        return ofOneSchool.stream().filter(s -> Boolean.TRUE.equals(s.getActive()))
                .min(Comparator.comparing(TkSite::getCreatedAt).thenComparing(TkSite::getId));
    }

    Optional<TkSite> main(String tenantId, String schoolId) {
        return mainOf(sites.findByTenantIdAndSchoolIdOrderByNameAsc(tenantId, schoolId));
    }

    /** Changes whenever what a form shows of the main location does; null without one. */
    static String mark(TkSite s) {
        return UUID.nameUUIDFromBytes(String.join("|", s.getId(), s.getLat().stripTrailingZeros().toPlainString(),
                s.getLng().stripTrailingZeros().toPlainString(), String.valueOf(s.getRadiusM()),
                String.valueOf(s.getAddress())).getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** Arithmetic on a number with an exponent in the millions takes seconds; no coordinate has one. */
    static boolean absurd(BigDecimal value) {
        return value != null && Math.abs((long) value.scale()) > 100;
    }

    /** A coordinate as the column keeps it. */
    static BigDecimal stored(BigDecimal value) {
        return value.setScale(6, RoundingMode.HALF_UP);
    }

    private static RuntimeException badLocation() {
        return AdminSupport.bad("INVALID_LOCATION", "Toạ độ không hợp lệ");
    }

    /** The main location as it was before a write. */
    private record MainSeen(String id, String address) {}

    private MainSeen seen(String tenantId, String schoolId) {
        return main(tenantId, schoolId).map(m -> new MainSeen(m.getId(), m.getAddress())).orElse(new MainSeen(null, null));
    }

    /**
     * School hears of a save of its main location, or of another one taking that place. The address goes with it only
     * when it is another than before, so one nobody touched never overwrites the school's.
     */
    private void tellSchool(String tenantId, String schoolId, String actorId, MainSeen before, String written) {
        MainSeen now = seen(tenantId, schoolId);
        if (now.equals(before) && !written.equals(now.id())) return;
        schoolSync.mainLocationChanged(tenantId, schoolId, now.equals(before) ? null : now.address(), actorId);
    }

    /** The checks, audit and cache eviction of a save, without telling school: for school's own form too. */
    SiteConfig write(String tenantId, SchoolScope scope, String actorId, String id, SiteCommand c) {
        TkSite row = id == null ? new TkSite() : sites.findByIdAndTenantId(id, tenantId).orElseThrow(siteNotFound());
        if (id != null) scope.require(row.getSchoolId());
        Map<String, Object> before = id == null ? null
                : AdminSupport.summary(site(row, isMain(tenantId, row)));
        String movedFrom = id == null ? null : row.getSchoolId();
        support.requireSchool(tenantId, scope, c.schoolId());
        if (id != null && c.revision() != null && !c.revision().equals(mark(row))) {
            throw new SchoolLocationException(HttpStatus.CONFLICT, "SCHOOL_LOCATION_CHANGED",
                    "Vị trí vừa được đổi ở nơi khác, tải lại rồi sửa");
        }
        String name = AdminSupport.text(c.name(), 255, "NAME_REQUIRED", "Nhập tên vị trí");
        if (c.lat() == null || c.lng() == null || absurd(c.lat()) || absurd(c.lng())) throw badLocation();
        if (c.lat().abs().compareTo(BigDecimal.valueOf(90)) > 0 && c.lat().abs().compareTo(BigDecimal.valueOf(180)) <= 0
                && c.lng().abs().compareTo(BigDecimal.valueOf(90)) <= 0) {
            throw AdminSupport.bad("LOCATION_SWAPPED", "Có thể bạn nhập ngược vĩ độ và kinh độ.");
        }
        if (c.lat().abs().compareTo(BigDecimal.valueOf(90)) > 0 || c.lng().abs().compareTo(BigDecimal.valueOf(180)) > 0) {
            throw badLocation();
        }
        int radius = c.radiusM() == null ? 150 : c.radiusM();
        if (radius < 50 || radius > 500) throw AdminSupport.bad("INVALID_RADIUS", "Bán kính phải từ 50 đến 500 m");
        if (c.address() != null && c.address().length() > 500) {
            throw AdminSupport.bad("ADDRESS_TOO_LONG", "Địa chỉ tối đa 500 ký tự");
        }
        row.setTenantId(tenantId);
        row.setSchoolId(c.schoolId());
        row.setName(name);
        row.setAddress(c.address() == null || c.address().isBlank() ? null : c.address().strip());
        // as the column keeps them, so what is answered now is what is read later
        row.setLat(stored(c.lat()));
        row.setLng(stored(c.lng()));
        row.setRadiusM(radius);
        row.setActive(c.active() == null || c.active());
        TkSite kept = sites.save(row);
        SiteConfig saved = site(kept, isMain(tenantId, kept));
        setups.evict(tenantId, c.schoolId());
        setups.evict(tenantId, movedFrom);
        support.auditChange(tenantId, actorId, id == null ? "CREATE_SITE" : "UPDATE_SITE", "SITE", saved.id(), before,
                AdminSupport.summary(saved));
        return saved;
    }

    @Transactional
    public void deleteSite(String tenantId, String actorId, String id) {
        deleteSite(tenantId, SchoolScope.TENANT, actorId, id);
    }

    @Transactional
    public void deleteSite(String tenantId, SchoolScope scope, String actorId, String id) {
        TkSite row = sites.findByIdAndTenantId(id, tenantId).orElseThrow(siteNotFound());
        scope.require(row.getSchoolId());
        MainSeen before = seen(tenantId, row.getSchoolId());
        boolean used = punches.existsByTenantIdAndSiteId(tenantId, id)
                || schoolPunches.existsByTenantIdAndSiteId(tenantId, id);
        if (used) {
            row.setActive(false);
        } else {
            sites.delete(row);
        }
        setups.evict(tenantId, row.getSchoolId());
        support.auditChange(tenantId, actorId, used ? "DEACTIVATE_SITE" : "DELETE_SITE", "SITE", id,
                AdminSupport.summary(site(row, id.equals(before.id()))), null);
        tellSchool(tenantId, row.getSchoolId(), actorId, before, id);
    }

    private boolean isMain(String tenantId, TkSite row) {
        return main(tenantId, row.getSchoolId()).map(m -> m.getId().equals(row.getId())).orElse(false);
    }

    private static SiteConfig site(TkSite s, boolean main) {
        return new SiteConfig(s.getId(), s.getSchoolId(), s.getName(), s.getAddress(), s.getLat(), s.getLng(),
                s.getRadiusM(), Boolean.TRUE.equals(s.getActive()), main, mark(s));
    }

    private static Supplier<RuntimeException> siteNotFound() {
        return () -> AdminSupport.notFound("Không tìm thấy vị trí chấm công");
    }
}
