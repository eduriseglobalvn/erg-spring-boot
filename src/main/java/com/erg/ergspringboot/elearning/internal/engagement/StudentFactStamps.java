package com.erg.ergspringboot.elearning.internal.engagement;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * What a student's PET or wallet was last brought up to date with, so a read that finds nothing new skips the scan of the whole
 * season (erg-system#639). The stamp is the student's hand-ins (each hand-in and each grade moves updated_at), the ended Town
 * matches of the class, and the Vietnam day. What it does not see (a deadline passing, an admin's pause) waits at most {@link #TTL}.
 * Held by this JVM only: a second one, or a restart, scans once more and writes nothing twice.
 */
final class StudentFactStamps {

    static final Duration TTL = Duration.ofMinutes(10);

    private static final String STAMP = """
            select concat_ws('|',
                (select count(*) || '/' || coalesce(max(a.updated_at)::text, '') from lms_attempts a
                 where a.tenant_id = :t and a.student_id = :s and a.submitted_at is not null),
                (select count(*) || '/' || coalesce(max(r.ended_at)::text, '') from game_room r
                 where r.tenant_id = :t and r.game_type = 'TOWN' and r.status = 'ENDED'
                   and r.class_id = (select academic_class_id from lms_students where tenant_id = :t and id = :s)))
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final Cache<String, String> done = Caffeine.newBuilder().maximumSize(20_000).expireAfterWrite(TTL).build();

    StudentFactStamps(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Read before the facts, so a hand-in landing in between makes the next read scan again. */
    String now(String tenantId, String studentId, String season) {
        return season + "|" + LocalDate.now(clock.withZone(LeaderboardXp.ZONE)) + "|"
                + jdbc.queryForObject(STAMP, new MapSqlParameterSource("t", tenantId).addValue("s", studentId), String.class);
    }

    boolean upToDate(String tenantId, String studentId, String stamp) {
        return stamp.equals(done.getIfPresent(tenantId + "|" + studentId));
    }

    /** Remembers the stamp once the transaction that wrote the facts commits; a rolled back one is scanned again. */
    void written(String tenantId, String studentId, String stamp) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                done.put(tenantId + "|" + studentId, stamp);
            }
        });
    }
}
