package com.erg.ergspringboot.school;

import com.erg.ergspringboot.school.persistence.SchoolOperationalProfileRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What the owner of the punch locations tells school when a school's main location changes. */
@Component
public class SchoolAddressSync {

    private final SchoolOperationalProfileRepository profiles;

    SchoolAddressSync(SchoolOperationalProfileRepository profiles) {
        this.profiles = profiles;
    }

    /** Copies the location's address to the school; a school's version moves only when its address does. */
    @Transactional
    @CacheEvict(cacheNames = {"lcmsSchoolDirectoryV2", "lcmsSchoolOperationsV2"}, allEntries = true)
    public void mainLocationChanged(String tenantId, String schoolId, String address, String actorId) {
        if (address == null || address.isBlank()) return;
        profiles.findBySchoolIdAndTenantId(schoolId, tenantId).filter(p -> !address.equals(p.getAddress())).ifPresent(p -> {
            p.setAddress(address);
            p.setUpdatedBy(actorId);
        });
    }
}
