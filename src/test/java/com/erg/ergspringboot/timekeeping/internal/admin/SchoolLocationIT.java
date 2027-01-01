package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.common.request.school.SchoolRequests.CreateSchoolRequest;
import com.erg.ergspringboot.common.request.school.SchoolRequests.SchoolLocationInput;
import com.erg.ergspringboot.common.request.school.SchoolRequests.UpdateSchoolRequest;
import com.erg.ergspringboot.common.response.school.SchoolResponses.SchoolResponse;
import com.erg.ergspringboot.exception.ApiException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.school.SchoolOperations;
import com.erg.ergspringboot.school.SchoolQueryOperations;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteConfig;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Issue 603: the location entered with the school is the punch location, one set of data seen from both screens. */
class SchoolLocationIT extends AdminITBase {

    @Autowired SchoolOperations schools;
    @Autowired SchoolQueryOperations queries;
    @Autowired SiteConfigService siteConfigs;

    private String tenant;
    private UserAccessContext everywhere;

    @BeforeEach
    void tenant() {
        tenant = "t603-" + UUID.randomUUID().toString().substring(0, 8);
        String actor = tenant + "-pdt";
        transactions.executeWithoutResult(tx -> jdbc.update("insert into users (id, tenant_id, email, full_name, status,"
                + " created_at, updated_at) values (?, ?, ?, 'PDT', 'active', now(), now())", actor, tenant, actor + "@example.test"));
        everywhere = new UserAccessContext(actor, tenant, List.of("*"), List.of("*"), null, null);
    }

    @Test
    void aSchoolCreatedWithALocationHasItInTheTimekeepingSettings() {
        SchoolResponse school = create("THCS Một", "12 Đường A", at("10.73687", "106.627142", 120, null));

        SiteConfig site = only(school.id());
        assertThat(site.name()).isEqualTo("THCS Một");
        assertThat(site.address()).isEqualTo("12 Đường A");
        assertThat(site.radiusM()).isEqualTo(120);
        assertThat(site.active()).isTrue();
        assertThat(site.main()).isTrue();
        assertThat(school.location().siteId()).isEqualTo(site.id());
        assertThat(school.location().lat()).isEqualByComparingTo("10.73687");
        assertThat(school.location().revision()).isNotBlank();
        flush();
        assertThat(workspace(school.id()).location()).isEqualTo(school.location());
        assertThat(workspace(school.id()).address()).isEqualTo("12 Đường A");
    }

    @Test
    void theRadiusIsAHundredWhenLeftOutAndNothingChangesWithoutALocation() {
        assertThat(create("Có vị trí", "1 A", at("10.7", "106.6", null, null)).location().radiusM()).isEqualTo(100);
        SchoolResponse bare = create("Chưa có", null, null);
        assertThat(bare.location()).isNull();
        assertThat(sites(bare.id())).isEmpty();
        assertThat(update(bare, "Số 2", null).location()).isNull();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void aBadLocationLeavesNeitherSchoolNorLocation() {
        fails(() -> create("Hỏng", null, at("10.7", "106.6", 100, null)), "ADDRESS_REQUIRED");
        fails(() -> create("Hỏng", "1 A", at("106.6", "10.7", 100, null)), "LOCATION_SWAPPED");
        fails(() -> create("Hỏng", "1 A", at("10.7", "200", 100, null)), "INVALID_LOCATION");
        fails(() -> create("Hỏng", "1 A", at(null, "106.6", 100, null)), "INVALID_LOCATION");
        fails(() -> create("Hỏng", "1 A", at("10.7", "106.6", 501, null)), "INVALID_RADIUS");

        assertThat(jdbc.queryForObject("select count(*) from education_units where tenant_id = ?", Integer.class, tenant)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from tk_sites where tenant_id = ?", Integer.class, tenant)).isZero();
        transactions.executeWithoutResult(tx -> jdbc.update("delete from users where id = ?", everywhere.userId()));
    }

    @Test
    void theSchoolFormEditsOnlyTheOldestActiveLocation() {
        SchoolResponse school = create("Nhiều điểm", "1 A", null);
        String off = site(school.id(), "Đã tắt", "10.1", false);
        String main = site(school.id(), "Cổng chính", "10.2", true);
        String side = site(school.id(), "Cổng phụ", "10.3", true);
        age(off, 3);
        age(main, 2);
        assertThat(sites(school.id())).filteredOn(SiteConfig::main).extracting(SiteConfig::id).containsExactly(main);

        SchoolResponse edited = update(fresh(school), "1 A", at("10.5", "106.5", 80, revision(school.id())));

        assertThat(edited.location().siteId()).isEqualTo(main);
        assertThat(sites(school.id())).extracting(SiteConfig::id, s -> s.lat().stripTrailingZeros().toPlainString(), SiteConfig::name)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(off, "10.1", "Đã tắt"),
                        org.assertj.core.groups.Tuple.tuple(main, "10.5", "Cổng chính"),
                        org.assertj.core.groups.Tuple.tuple(side, "10.3", "Cổng phụ"));
    }

    @Test
    void theAddressStaysTheSameFromEitherScreen() {
        SchoolResponse school = create("Địa chỉ", "1 A", at("10.7", "106.6", 100, null));
        SchoolResponse renamed = update(school, "2 B", null);
        assertThat(only(school.id()).address()).isEqualTo("2 B");
        assertThat(update(renamed, "", null).address()).as("a blank address does not wipe the location's").isEqualTo("2 B");

        SiteConfig site = only(school.id());
        long version = workspace(school.id()).version();
        siteConfigs.saveSite(tenant, "pdt", site.id(), new SiteCommand(school.id(), site.name(), "3 C", site.lat(),
                site.lng(), site.radiusM(), true, null));
        flush();

        assertThat(workspace(school.id()).address()).isEqualTo("3 C");
        assertThat(workspace(school.id()).version()).isGreaterThan(version);
    }

    @Test
    void anEditOfALocationChangedElsewhereIsRefusedWithItsOwnCode() {
        SchoolResponse bare = create("Bị đổi", "1 A", null);
        String added = site(bare.id(), "Cổng", "10.2", true);
        fails(() -> update(bare, "1 A", at("10.5", "106.5", 80, null)), "SCHOOL_LOCATION_CHANGED");

        String seen = revision(bare.id());
        siteConfigs.saveSite(tenant, "pdt", added, new SiteCommand(bare.id(), "Cổng", "1 A", new BigDecimal("10.9"),
                new BigDecimal("106.6"), 100, true, null));
        flush();
        fails(() -> update(bare, "1 A", at("10.5", "106.5", 80, seen)), "SCHOOL_LOCATION_CHANGED");
        assertThat(only(bare.id()).lat()).isEqualByComparingTo("10.9");
    }

    @Test
    void sendingTheSameLocationBackChangesNothing() {
        SchoolResponse school = create("Giữ nguyên", "1 A", at("10.7", "106.6", 100, null));
        SchoolResponse again = update(school, "1 A", at("10.7", "106.6", 100, school.location().revision()));
        assertThat(again.location()).isEqualTo(school.location());
        flush();
        assertThat(jdbc.queryForObject("select count(*) from tk_audit_log where tenant_id = ? and action like '%_SITE'",
                Integer.class, tenant)).isOne();
    }

    @Test
    void theListSaysWhichSchoolsHaveALocationAndOthersSchoolsAreOutOfReach() {
        String with = create("A có", "1 A", at("10.7", "106.6", 100, null)).id();
        SchoolResponse without = create("B chưa", null, null);
        flush();

        assertThat(queries.directory(tenant, List.of(), true, null, null, null, 0, 20).items())
                .extracting(i -> i.id() + " " + i.hasLocation())
                .containsExactlyInAnyOrder(with + " true", without.id() + " false");
        UserAccessContext other = new UserAccessContext(everywhere.userId(), tenant, List.of(with), List.of("*"), null, null);
        assertThatThrownBy(() -> schools.update(without.id(), request(without, "1 A", at("10.7", "106.6", 100, null)), other))
                .isInstanceOf(ForbiddenException.class);
        assertThat(sites(without.id())).isEmpty();
    }

    @Test
    void thePunchScreenDoesNotOverwriteWhatTheSchoolFormChanged() {
        SchoolResponse school = create("Tab cũ", "1 A", at("10.7", "106.6", 100, null));
        SiteConfig opened = only(school.id());
        update(school, "2 B", at("10.8", "106.6", 100, school.location().revision()));

        fails(() -> punchSave(opened, opened.address(), "10.7", 120, opened.revision()), "SCHOOL_LOCATION_CHANGED");
        assertThat(only(school.id()).address()).isEqualTo("2 B");
        assertThat(only(school.id()).lat()).isEqualByComparingTo("10.8");

        SiteConfig now = only(school.id());
        SiteConfig saved = punchSave(now, now.address(), "10.8", 120, now.revision());
        assertThat(saved.revision()).isNotEqualTo(now.revision());
        assertThat(punchSave(saved, saved.address(), "10.9", 120, null).lat()).as("an old client").isEqualByComparingTo("10.9");
    }

    @Test
    void savingTheMainLocationAlwaysMovesTheSchoolVersion() {
        SchoolResponse school = create("Version", "1 A", at("10.7", "106.6", 100, null));
        SiteConfig site = only(school.id());
        long version = workspace(school.id()).version();

        siteConfigs.saveSite(tenant, "pdt", site.id(), new SiteCommand(school.id(), "Tên mới", "1 A", site.lat(),
                site.lng(), 100, true, null));
        flush();
        long afterPunchSave = workspace(school.id()).version();
        assertThat(afterPunchSave).isGreaterThan(version);

        fails(() -> update(school, "1 A", at("10.7", "106.6", 100, school.location().revision())), "CONFLICT");

        SchoolResponse saved = update(fresh(school), "1 A", at("10.7", "106.6", 100, revision(school.id())));
        assertThat(saved.version()).isGreaterThan(afterPunchSave).isEqualTo(workspace(school.id()).version());

        // the same person saving the same thing again: nothing else would move the version
        assertThat(update(fresh(school), "1 A", at("10.7", "106.6", 100, revision(school.id()))).version())
                .isGreaterThan(saved.version());
    }

    @Test
    void anAddressNobodyTouchedNeverOverwritesTheOtherOne() {
        SchoolResponse school = create("Hai địa chỉ", "1 A", at("10.7", "106.6", 100, null));
        jdbc.update("update tk_sites set address = 'Cổng sau' where tenant_id = ?", tenant);
        entityManager.clear();

        SchoolResponse renamed = update(school, "1 A", null);
        assertThat(only(school.id()).address()).isEqualTo("Cổng sau");
        update(renamed, "1 A", at("10.8", "106.6", 100, revision(school.id())));
        assertThat(only(school.id()).address()).isEqualTo("Cổng sau");

        SiteConfig site = only(school.id());
        punchSave(site, site.address(), "10.8", 130, null);
        assertThat(workspace(school.id()).address()).isEqualTo("1 A");
    }

    @Test
    void switchingOffOrDeletingTheMainLocationHandsTheAddressOn() {
        SchoolResponse school = create("Tắt xoá", "1 A", at("10.7", "106.6", 100, null));
        SiteConfig first = only(school.id());
        String second = siteConfigs.saveSite(tenant, "pdt", null, new SiteCommand(school.id(), "Cổng 2", "3 Z",
                new BigDecimal("10.2"), new BigDecimal("106.6"), 100, true, null)).id();
        flush();
        age(first.id(), 2);
        long version = workspace(school.id()).version();

        siteConfigs.saveSite(tenant, "pdt", first.id(), new SiteCommand(school.id(), first.name(), "1 A", first.lat(),
                first.lng(), 100, false, null));
        flush();
        assertThat(workspace(school.id()).location().siteId()).isEqualTo(second);
        assertThat(workspace(school.id()).address()).isEqualTo("3 Z");
        assertThat(workspace(school.id()).version()).isGreaterThan(version);

        siteConfigs.deleteSite(tenant, "pdt", second);
        flush();
        assertThat(workspace(school.id()).location()).isNull();
        assertThat(workspace(school.id()).address()).isEqualTo("3 Z");
        assertThat(jdbc.queryForObject("select detail::text from tk_audit_log where tenant_id = ? and action = 'DELETE_SITE'",
                String.class, tenant)).containsPattern("\"main\":\\s*true");
    }

    @Test
    void deletingTheMainLocationHandsItsAddressToTheSchool() {
        SchoolResponse school = create("Xoá chính", "1 A", at("10.7", "106.6", 100, null));
        SiteConfig first = only(school.id());
        siteConfigs.saveSite(tenant, "pdt", null, new SiteCommand(school.id(), "Cổng 2", "3 Z", new BigDecimal("10.2"),
                new BigDecimal("106.6"), 100, true, null));
        flush();
        age(first.id(), 2);
        long version = workspace(school.id()).version();

        siteConfigs.deleteSite(tenant, "pdt", first.id());
        flush();

        assertThat(workspace(school.id()).address()).isEqualTo("3 Z");
        assertThat(workspace(school.id()).version()).isGreaterThan(version);
    }

    @Test
    void aSchoolWhoseOnlyLocationIsSwitchedOffHasNone() {
        String school = create("Đã tắt hết", "1 A", null).id();
        site(school, "Đã tắt", "10.1", false);

        assertThat(queries.directory(tenant, List.of(), true, null, null, null, 0, 20).items())
                .extracting(i -> i.hasLocation()).containsExactly(false);
    }

    @Test
    void aPunchScreenSaveIsSeenAtOnceByTheSchoolScreen() {
        SchoolResponse school = create("Cache", "1 A", at("10.7", "106.6", 100, null));
        flush();
        assertThat(queries.operations(tenant, school.id(), true, true, true, true, Set.of()).school().address()).isEqualTo("1 A");

        SiteConfig site = only(school.id());
        punchSave(site, "9 K", "10.7", 100, null);

        assertThat(queries.operations(tenant, school.id(), true, true, true, true, Set.of()).school().address()).isEqualTo("9 K");
    }

    @Test
    @org.junit.jupiter.api.Timeout(30)
    void aCoordinateWithAHugeExponentIsRefusedAtOnce() {
        SchoolResponse school = create("Số mũ", "1 A", at("10.7", "106.6", 100, null));
        long start = System.nanoTime();
        for (String huge : List.of("1E-20000000", "1E+20000000")) {
            fails(() -> update(fresh(school), "1 A", at(huge, "106.6", 100, school.location().revision())), "INVALID_LOCATION");
            fails(() -> create("Số mũ 2", "1 A", at("10.7", huge, 100, null)), "INVALID_LOCATION");
        }
        assertThat(java.time.Duration.ofNanos(System.nanoTime() - start)).isLessThan(java.time.Duration.ofSeconds(3));
    }

    // ---- helpers

    /** The school as a form opened now would hold it: only the version matters to an update. */
    private SchoolResponse fresh(SchoolResponse school) {
        flush();
        return new SchoolResponse(school.id(), null, null, null, null, null, null, null, null, null,
                workspace(school.id()).version(), null, null, null);
    }

    private SiteConfig punchSave(SiteConfig site, String address, String lat, int radius, String revision) {
        SiteConfig saved = siteConfigs.saveSite(tenant, "pdt", site.id(), new SiteCommand(site.schoolId(), site.name(),
                address, new BigDecimal(lat), site.lng(), radius, true, revision));
        flush();
        return saved;
    }

    private SchoolResponse create(String name, String address, SchoolLocationInput location) {
        return schools.create(new CreateSchoolRequest(name, "PRIMARY", 2026, address, null, null, null, null, null,
                location), everywhere);
    }

    private static UpdateSchoolRequest request(SchoolResponse school, String address, SchoolLocationInput location) {
        return new UpdateSchoolRequest(school.version(), null, null, address, null, null, null, null, null, location);
    }

    private SchoolResponse update(SchoolResponse school, String address, SchoolLocationInput location) {
        flush();
        return schools.update(school.id(), request(school, address, location), everywhere);
    }

    private static SchoolLocationInput at(String lat, String lng, Integer radius, String revision) {
        return new SchoolLocationInput(lat == null ? null : new BigDecimal(lat), new BigDecimal(lng), radius, revision);
    }

    private static void fails(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    private List<SiteConfig> sites(String school) {
        return siteConfigs.sites(tenant, school);
    }

    private SiteConfig only(String school) {
        List<SiteConfig> all = sites(school);
        assertThat(all).hasSize(1);
        return all.getFirst();
    }

    private String site(String school, String name, String lat, boolean active) {
        String id = siteConfigs.saveSite(tenant, "pdt", null, new SiteCommand(school, name, "1 A", new BigDecimal(lat),
                new BigDecimal("106.6"), 100, active, null)).id();
        flush();
        return id;
    }

    private void age(String site, int days) {
        jdbc.update("update tk_sites set created_at = now() - make_interval(days => ?) where id = ?", days, site);
        entityManager.clear();
    }

    private String revision(String school) {
        flush();
        return workspace(school).location().revision();
    }

    private com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolOperationsProfile workspace(String school) {
        cacheManager.getCache("lcmsSchoolOperations").clear();
        return queries.operations(tenant, school, true, true, true, true, Set.of()).school();
    }
}
