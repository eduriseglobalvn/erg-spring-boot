package com.erg.ergspringboot.school;

import com.erg.ergspringboot.school.persistence.SchoolOperationalProfileRepository;
import java.time.OffsetDateTime;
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

    /**
     * Moves the school's version, so a form opened before this has to reload, and copies the location's address when
     * one is given.
     */
    @Transactional
    @CacheEvict(cacheNames = {"lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public void mainLocationChanged(String tenantId, String schoolId, String address, String actorId) {
        profiles.findBySchoolIdAndTenantId(schoolId, tenantId).ifPresent(p -> {
            if (address != null && !address.isBlank()) p.setAddress(address);
            p.setUpdatedBy(actorId);
            p.setUpdatedAt(OffsetDateTime.now());
        });
    }
}
