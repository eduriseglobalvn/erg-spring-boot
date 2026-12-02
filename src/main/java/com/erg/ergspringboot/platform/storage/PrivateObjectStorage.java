package com.erg.ergspringboot.platform.storage;

import java.net.URI;
import java.time.Duration;

/** Private object store (punch selfies, AMS asset photos): nothing in it is ever publicly readable, reads go through short-lived URLs. */
public interface PrivateObjectStorage {

    void put(String key, byte[] bytes, String contentType);

    URI presignGet(String key, Duration ttl);

    /** Idempotent: deleting a missing object succeeds. */
    void delete(String key);
}
