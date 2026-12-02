package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetEvent;
import com.erg.ergspringboot.ams.persistence.AmsAssetEventRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Component;

/** Writes the per-asset history. Joins the transaction of the caller. */
@Component
class EventRecorder {

    private final AmsAssetEventRepository events;
    private final AmsActors actors;
    private final Clock clock;

    EventRecorder(AmsAssetEventRepository events, AmsActors actors, Clock clock) {
        this.events = events;
        this.actors = actors;
        this.clock = clock;
    }

    void record(Actor actor, AmsAsset asset, EventKind kind, String title, String refCode) {
        recordAll(actor, List.of(asset), kind, title, refCode);
    }

    void recordAll(Actor actor, Collection<AmsAsset> assets, EventKind kind, String title, String refCode) {
        String name = actors.nameOf(actor);
        OffsetDateTime at = OffsetDateTime.now(clock);
        events.saveAll(assets.stream().map(asset -> {
            AmsAssetEvent event = new AmsAssetEvent();
            event.setTenantId(actor.tenantId());
            event.setAssetId(asset.getId());
            event.setAt(at);
            event.setKind(kind.wire());
            event.setTitle(title);
            event.setActorId(actor.userId());
            event.setActorName(name);
            event.setRefCode(refCode);
            return event;
        }).toList());
    }
}
