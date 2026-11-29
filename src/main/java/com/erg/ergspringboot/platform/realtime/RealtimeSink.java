package com.erg.ergspringboot.platform.realtime;

/** Where a channel writes the frames of one subscription. Safe to call from any thread. */
public interface RealtimeSink {

    /** Sends a ready JSON frame shaped {@code {"topic","type","data","seq"?}}. */
    void send(String frameJson);

    /** Ends this subscription from the server side; the client gets {@code {"op":"closed","topic":...}}. */
    void close();
}
