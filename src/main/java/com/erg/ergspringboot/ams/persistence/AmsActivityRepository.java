package com.erg.ergspringboot.ams.persistence;

import java.time.OffsetDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AmsActivityRepository extends JpaRepository<AmsActivity, String> {

    /** {@code actor} is a lower-cased name fragment ("" for any); {@code actorId} the exact user id. */
    @Query("""
            select a from AmsActivity a where a.tenantId = :tenantId
              and (:actor = '' or lower(a.actorName) like concat('%', :actor, '%') or a.actorId = :actorId)
              and a.at >= :from and a.at < :to
            order by a.at desc, a.id desc
            """)
    Page<AmsActivity> search(@Param("tenantId") String tenantId, @Param("actor") String actor,
            @Param("actorId") String actorId, @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to,
            Pageable pageable);
}
