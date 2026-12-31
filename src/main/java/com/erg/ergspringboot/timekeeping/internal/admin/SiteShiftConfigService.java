package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ShiftCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ShiftConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteConfig;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.schedule.ShiftRules;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkDayRepository;
import com.erg.ergspringboot.timekeeping.internal.schedule.SchoolSetupCache;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRemoteRuleRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.timekeeping.persistence.TkShiftRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSite;
import com.erg.ergspringboot.timekeeping.persistence.TkSiteRepository;
import java.math.BigDecimal;
import java.util.stream.Stream;
import java.util.UUID;
import java.util.Optional;
import java.util.HashMap;
import java.util.Comparator;
import java.util.Collection;
import java.nio.charset.StandardCharsets;
import java.math.RoundingMode;
import com.erg.ergspringboot.school.SchoolAddressSync;
import com.erg.ergspringboot.school.SchoolLocationException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A04 punch sites and shifts. Rows are read with the caller's tenant, school ids are checked against it, every
 * write is audited (before/after), and a site or shift already used by punches/days/rules is deactivated instead
 * of deleted (a company shift, one without a school, is never deleted). One active shift per weekday within the company
 * and within a school; no overnight shifts (02:00–23:00).
 */
@Service
public class SiteShiftConfigService {

    private static final LocalTime EARLIEST_START = LocalTime.of(2, 0);
    private static final LocalTime LATEST_END = LocalTime.of(23, 0);
    private static final Set<BigDecimal> UNITS = Set.of(new BigDecimal("0.5"), new BigDecimal("1.0"));

    private final TkSiteRepository sites;
    private final TkShiftRepository shifts;
    private final TkRemoteRuleRepository remoteRules;
    private final TkPunchRepository punches;
    private final TkDayRepository days;
    private final TkSchoolPunchRepository schoolPunches;
    private final AdminSupport support;
    private final SchoolSetupCache setups;
    private final CompanySettingsService companySettings;
    private final SchoolAddressSync schoolSync;

    SiteShiftConfigService(TkSiteRepository sites, TkShiftRepository shifts, TkRemoteRuleRepository remoteRules,
            TkPunchRepository punches, TkDayRepository days, AdminSupport support, SchoolSetupCache setups,
            CompanySettingsService companySettings, TkSchoolPunchRepository schoolPunches, SchoolAddressSync schoolSync) {
        this.schoolSync = schoolSync;
        this.schoolPunches = schoolPunches;
        this.companySettings = companySettings;
        this.setups = setups;
        this.sites = sites;
        this.shifts = shifts;
        this.remoteRules = remoteRules;
        this.punches = punches;
        this.days = days;
        this.support = support;
    }

    // ---- sites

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

    // ---- shifts

    @Transactional(readOnly = true)
    public List<ShiftConfig> shifts(String tenantId, String schoolId) {
        return shifts(tenantId, SchoolScope.TENANT, schoolId);
    }

    @Transactional(readOnly = true)
    public List<ShiftConfig> shifts(String tenantId, SchoolScope scope, String schoolId) {
        // company shifts are read with the company settings; this list stays the schools' own
        List<TkShift> rows = schoolId == null
                ? shifts.findByTenantId(tenantId).stream()
                        .filter(s -> !s.isCompany() && scope.allows(s.getSchoolId())).toList()
                : shifts.findByTenantIdAndSchoolIdOrderByStartTimeAsc(tenantId,
                        support.requireSchool(tenantId, scope, schoolId).getId());
        // a replaced row only rebuilds past days: editing it is refused, so it is not offered
        return rows.stream().filter(s -> s.getReplacedBy() == null).map(SiteShiftConfigService::shift).toList();
    }

    @Transactional
    public ShiftConfig saveShift(String tenantId, String actorId, String id, ShiftCommand c) {
        return saveShift(tenantId, SchoolScope.TENANT, actorId, id, c);
    }

    @Transactional
    public ShiftConfig saveShift(String tenantId, SchoolScope scope, String actorId, String id, ShiftCommand c) {
        if (c == null) throw AdminSupport.bad("BODY_REQUIRED", "Thiếu dữ liệu");
        boolean company = c.schoolId() == null; // no school = a company shift, for the whole tenant
        if (company) scope.requireWide();
        // school shifts too: two concurrent edits of one row must not each write a successor
        support.lockCompanyRule(tenantId);
        TkShift existing = id == null ? null : shifts.findByIdAndTenantId(id, tenantId).orElseThrow(shiftNotFound());
        if (existing != null) {
            scope.requireRow(existing.getSchoolId());
            requireNotReplaced(existing);
        }
        Map<String, Object> before = existing == null ? null : AdminSupport.summary(shift(existing));
        if (existing != null && existing.isCompany() != company) {
            throw AdminSupport.bad("SHIFT_SCOPE_FIXED", "Không chuyển ca giữa công ty và cơ sở được");
        }
        if (!company) support.requireSchool(tenantId, scope, c.schoolId());
        String name = AdminSupport.text(c.name(), 255, "NAME_REQUIRED", "Nhập tên ca");
        if (c.startTime() == null || c.endTime() == null || c.startTime().isBefore(EARLIEST_START)
                || c.endTime().isAfter(LATEST_END) || !c.endTime().isAfter(c.startTime())) {
            throw AdminSupport.bad("INVALID_SHIFT_TIME", "Giờ ca phải trong 02:00–23:00 và giờ ra sau giờ vào");
        }
        BigDecimal units = c.workUnits() == null ? BigDecimal.ONE : c.workUnits();
        if (UNITS.stream().noneMatch(u -> u.compareTo(units) == 0)) {
            throw AdminSupport.bad("INVALID_WORK_UNITS", "Số công của ca là 0,5 hoặc 1");
        }
        if (c.weekdays() == null || c.weekdays().isEmpty()
                || c.weekdays().stream().anyMatch(d -> d == null || d < 1 || d > 7)) {
            throw AdminSupport.bad("INVALID_WEEKDAYS", "Chọn ngày trong tuần (1–7)");
        }
        Integer[] weekdays = c.weekdays().stream().distinct().sorted().toArray(Integer[]::new);
        boolean active = c.active() == null || c.active();
        TkShift row = existing == null ? new TkShift() : existing;
        String movedFrom = existing == null ? null : existing.getSchoolId();
        boolean revives = existing != null && active && existing.getDeactivatedAt() != null;
        // a company shift from an earlier day already decided that day, with or without day rows on it
        if (revives || (existing != null && rewritesHistory(existing, c, units, weekdays)
                && (days.existsByTenantIdAndShiftId(tenantId, existing.getId())
                        || company && ShiftRules.startedBy(existing, support.today().minusDays(1))))) {
            // days built on this row keep it, and a retired row never comes back (it would cover its retired days):
            // the edit becomes a new row in effect from today
            retire(existing, true);
            shifts.save(existing);
            row = new TkShift();
        }
        if (active) {
            requireNoOverlap(tenantId, c.schoolId(), row.getId(), Arrays.asList(weekdays));
            if (company) requireClosesAfter(tenantId, c.endTime());
        }
        row.setTenantId(tenantId);
        row.setSchoolId(c.schoolId());
        row.setName(name);
        row.setStartTime(c.startTime());
        row.setEndTime(c.endTime());
        row.setWorkUnits(units.setScale(1));
        row.setWeekdays(weekdays);
        // a new shift is in effect from today (server clock), never retroactively
        if (row != existing) row.setCreatedAt(support.clock().instant().atOffset(ZoneOffset.UTC));
        retire(row, !active);
        boolean replaced = existing != null && row != existing;
        ShiftConfig saved = shift(shifts.save(row));
        if (replaced) existing.setReplacedBy(saved.id());
        evict(tenantId, c.schoolId());
        setups.evict(tenantId, movedFrom);
        if (replaced) remoteRules.repointShift(tenantId, existing.getId(), saved.id());
        String action = existing == null ? "CREATE_SHIFT" : replaced ? "REPLACE_SHIFT" : "UPDATE_SHIFT";
        support.auditChange(tenantId, actorId, action, "SHIFT", saved.id(), before, AdminSupport.summary(saved));
        return saved;
    }

    @Transactional
    public void deleteShift(String tenantId, String actorId, String id) {
        deleteShift(tenantId, SchoolScope.TENANT, actorId, id);
    }

    @Transactional
    public void deleteShift(String tenantId, SchoolScope scope, String actorId, String id) {
        support.lockCompanyRule(tenantId); // before the read, so a concurrent replacement is seen
        TkShift row = shifts.findByIdAndTenantId(id, tenantId).orElseThrow(shiftNotFound());
        scope.requireRow(row.getSchoolId());
        requireNotReplaced(row);
        boolean company = row.isCompany();
        // a company shift is never removed: its creation day is where the company rule starts
        boolean used = company || punches.existsByTenantIdAndShiftId(tenantId, id) || days.existsByTenantIdAndShiftId(tenantId, id)
                || remoteRules.existsByTenantIdAndShiftId(tenantId, id);
        if (used) {
            retire(row, true);
        } else {
            shifts.delete(row);
        }
        evict(tenantId, row.getSchoolId());
        support.auditChange(tenantId, actorId, used ? "DEACTIVATE_SHIFT" : "DELETE_SHIFT", "SHIFT", id,
                AdminSupport.summary(shift(row)), null);
    }

    private static void requireNotReplaced(TkShift row) {
        if (row.getReplacedBy() != null) {
            throw AdminSupport.conflict("SHIFT_REPLACED", "Ca này đã được thay bằng bản mới, tải lại danh sách");
        }
    }

    /** Anything but the name changes how the row's past days are rebuilt. */
    private static boolean rewritesHistory(TkShift row, ShiftCommand c, BigDecimal units, Integer[] weekdays) {
        return !Objects.equals(c.schoolId(), row.getSchoolId()) || !c.startTime().equals(row.getStartTime())
                || !c.endTime().equals(row.getEndTime()) || units.compareTo(row.getWorkUnits()) != 0
                || !Arrays.equals(weekdays, row.getWeekdays());
    }

    /**
     * A retired shift keeps rebuilding the days before its deactivation day and applies to none after it. It retires
     * today, or tomorrow when someone has already punched on it today so that day's work is kept. For a company shift
     * any punch of the tenant on a weekday it covers counts: on the rule's first day punches carry a school shift.
     */
    private void retire(TkShift row, boolean retired) {
        if (retired && row.getDeactivatedAt() == null) {
            LocalDate today = support.today();
            boolean punched = row.getId() != null && (!row.isCompany()
                    ? punches.existsByTenantIdAndShiftIdAndWorkDate(row.getTenantId(), row.getId(), today)
                    : Arrays.asList(row.getWeekdays()).contains(today.getDayOfWeek().getValue())
                            && punches.existsByTenantIdAndWorkDate(row.getTenantId(), today));
            row.setDeactivatedAt(punched ? today.plusDays(1).atStartOfDay(WorkContextResolver.ZONE).toInstant()
                    : support.clock().instant());
        }
        if (!retired) row.setDeactivatedAt(null);
        row.setActive(!retired);
    }

    /** One active shift per weekday within the company, and within one school. */
    private void requireNoOverlap(String tenantId, String schoolId, String rowId, List<Integer> weekdays) {
        for (TkShift other : shifts.findByTenantIdAndSchoolIdAndActiveTrueOrderByStartTimeAsc(tenantId, schoolId)) {
            if (other.getId().equals(rowId)) continue;
            String taken = Arrays.stream(other.getWeekdays()).filter(weekdays::contains).sorted()
                    .map(d -> d == 7 ? "chủ nhật" : "thứ " + (d + 1)).collect(Collectors.joining(", "));
            if (!taken.isEmpty()) {
                throw AdminSupport.conflict("SHIFT_OVERLAP", "Trùng " + taken + " với \"" + other.getName() + "\"");
            }
        }
    }

    /** The company's OUT window must still be open when the shift ends. */
    private void requireClosesAfter(String tenantId, LocalTime end) {
        if (end.toSecondOfDay() / 60 >= companySettings.companyPolicy(tenantId, support.today()).getOutClosesAtMin()) {
            throw AdminSupport.bad("INVALID_SHIFT_TIME", "Giờ tan ca phải trước giờ đóng chấm ra");
        }
    }

    private void evict(String tenantId, String schoolId) {
        setups.evict(tenantId, schoolId == null ? SchoolSetupCache.COMPANY : schoolId);
    }

    private static SiteConfig site(TkSite s, boolean main) {
        return new SiteConfig(s.getId(), s.getSchoolId(), s.getName(), s.getAddress(), s.getLat(), s.getLng(),
                s.getRadiusM(), Boolean.TRUE.equals(s.getActive()), main, mark(s));
    }

    static ShiftConfig shift(TkShift s) {
        return new ShiftConfig(s.getId(), s.getSchoolId(), s.getName(), s.getStartTime(), s.getEndTime(),
                s.getWorkUnits(), s.getWeekdays() == null ? List.of() : List.of(s.getWeekdays()),
                Boolean.TRUE.equals(s.getActive()));
    }

    private static Supplier<RuntimeException> siteNotFound() {
        return () -> AdminSupport.notFound("Không tìm thấy vị trí chấm công");
    }

    private static Supplier<RuntimeException> shiftNotFound() {
        return () -> AdminSupport.notFound("Không tìm thấy ca");
    }
}
