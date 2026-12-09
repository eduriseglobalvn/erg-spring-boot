package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Topic {@code student:<loginId>}: push-only nudges ("assignments" changed) for the signed-in learner themself. */
@Component
class StudentRealtimeChannel implements RealtimeChannel {

    static final String PREFIX = "student";

    @Override
    public String prefix() {
        return PREFIX;
    }

    @Override
    public RealtimeSubscription subscribe(Caller caller, String key, JsonNode data, RealtimeSink sink) {
        if (caller.principal() == null || !key.equals(caller.principal().userId())) {
            throw new RealtimeRejection("FORBIDDEN", "Not your topic");
        }
        return RealtimeSubscription.NONE;
    }
}
