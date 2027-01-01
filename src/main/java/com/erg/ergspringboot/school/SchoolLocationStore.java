package com.erg.ergspringboot.school;

import com.erg.ergspringboot.common.request.school.SchoolRequests.SchoolLocationInput;
import com.erg.ergspringboot.common.response.school.SchoolResponses.SchoolLocation;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/**
 * Where a school's punch locations live. The timekeeping module owns the data and implements this, so that school
 * never depends on it. Every write joins the caller's transaction.
 */
public interface SchoolLocationStore {

    /** The school's main location: the oldest one switched on. */
    Optional<SchoolLocation> main(String tenantId, String schoolId);

    /** Which of {@code schoolIds} have a main location, in one query. */
    Set<String> located(String tenantId, Collection<String> schoolIds);

    /**
     * Creates or changes the main location, with the rules and audit of the timekeeping settings. An existing one takes
     * {@code address} only when {@code addressChanged}.
     */
    void save(String tenantId, String actorId, String schoolId, String schoolName, String address,
            boolean addressChanged, SchoolLocationInput input);

    /** Gives the main location, if there is one, the address of the school. */
    void copyAddress(String tenantId, String actorId, String schoolId, String address);
}
