package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.common.request.school.SchoolRequests.SchoolLocationInput;
import com.erg.ergspringboot.common.response.school.SchoolResponses.SchoolLocation;
import com.erg.ergspringboot.school.SchoolLocationStore;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteCommand;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.persistence.TkSite;
import com.erg.ergspringboot.timekeeping.persistence.TkSiteRepository;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** School's view of the punch locations. The caller has already checked who may edit the school. */
@Component
class SchoolLocations implements SchoolLocationStore {

    /** What a location entered with the school gets; the timekeeping settings keep their own default. */
    private static final int DEFAULT_RADIUS_M = 100;

    private final SiteShiftConfigService siteShifts;
    private final TkSiteRepository sites;

    SchoolLocations(SiteShiftConfigService siteShifts, TkSiteRepository sites) {
        this.siteShifts = siteShifts;
        this.sites = sites;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SchoolLocation> main(String tenantId, String schoolId) {
        return siteShifts.main(tenantId, schoolId).map(s -> new SchoolLocation(s.getId(), s.getLat(), s.getLng(),
                s.getRadiusM(), SiteShiftConfigService.mark(s)));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> located(String tenantId, Collection<String> schoolIds) {
        if (schoolIds.isEmpty()) return Set.of();
        return sites.findByTenantIdAndSchoolIdInAndActiveTrue(tenantId, schoolIds).stream().map(TkSite::getSchoolId)
                .collect(Collectors.toSet());
    }

    @Override
    @Transactional
    public void save(String tenantId, String actorId, String schoolId, String schoolName, String address,
            boolean addressChanged, SchoolLocationInput input) {
        TkSite main = siteShifts.main(tenantId, schoolId).orElse(null);
        Integer radius = input.radiusM() != null ? input.radiusM() : main != null ? main.getRadiusM() : DEFAULT_RADIUS_M;
        // an address nobody touched does not replace the one the location has
        String kept = main == null || addressChanged || main.getAddress() == null ? address : main.getAddress();
        if (main != null && same(main.getLat(), input.lat()) && same(main.getLng(), input.lng())
                && radius.equals(main.getRadiusM()) && Objects.equals(main.getAddress(), kept)) {
            return;
        }
        String name = main != null ? main.getName() : schoolName.substring(0, Math.min(255, schoolName.length()));
        write(tenantId, actorId, main, new SiteCommand(schoolId, name, kept, input.lat(), input.lng(), radius, true, null));
    }

    @Override
    @Transactional
    public void copyAddress(String tenantId, String actorId, String schoolId, String address) {
        siteShifts.main(tenantId, schoolId).filter(main -> !address.equals(main.getAddress()))
                .ifPresent(main -> write(tenantId, actorId, main, new SiteCommand(schoolId, main.getName(), address,
                        main.getLat(), main.getLng(), main.getRadiusM(), true, null)));
    }

    private void write(String tenantId, String actorId, TkSite main, SiteCommand command) {
        siteShifts.write(tenantId, SchoolScope.TENANT, actorId, main == null ? null : main.getId(), command);
    }

    /** As stored: six decimals. */
    private static boolean same(BigDecimal stored, BigDecimal sent) {
        return sent != null && !SiteShiftConfigService.absurd(sent) && stored.compareTo(SiteShiftConfigService.stored(sent)) == 0;
    }
}
