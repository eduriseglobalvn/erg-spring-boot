package com.erg.ergspringboot.platform.realtime;

import tools.jackson.databind.JsonNode;

/** One socket's live subscription to a topic, as kept by the channel that accepted it. */
public interface RealtimeSubscription {

    RealtimeSubscription NONE = new RealtimeSubscription() { };

    /** A {@code {"op":"msg"}} frame from the client. Server-push-only channels ignore it. */
    default void onMessage(String type, JsonNode data) {
    }

    /** The client unsubscribed or the socket closed. Not called after {@link RealtimeSink#close()}. */
    default void onClose() {
    }
}
