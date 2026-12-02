package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.persistence.AmsActivity;
import com.erg.ergspringboot.ams.persistence.AmsActivityRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import org.springframework.stereotype.Component;

/** The admin activity log: one row per AMS command, written in the command's transaction. No tokens, no personal data in the summary. */
@Component
class ActivityLog {

    private final AmsActivityRepository log;
    private final AmsActors actors;
    private final Clock clock;

    ActivityLog(AmsActivityRepository log, AmsActors actors, Clock clock) {
        this.log = log;
        this.actors = actors;
        this.clock = clock;
    }

    void record(Actor actor, String action, String targetType, String targetId, String summary) {
        AmsActivity row = new AmsActivity();
        row.setTenantId(actor.tenantId());
        row.setAt(OffsetDateTime.now(clock));
        row.setActorId(actor.userId());
        row.setActorName(actors.nameOf(actor));
        row.setAction(action);
        row.setTargetType(targetType);
        row.setTargetId(targetId);
        row.setSummary(summary.length() > 500 ? summary.substring(0, 500) : summary);
        log.save(row);
    }
}
