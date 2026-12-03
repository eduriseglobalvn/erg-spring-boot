package com.erg.ergspringboot.lms.internal.quiz.runtime;

import com.erg.ergspringboot.utils.IdGenerator;
import com.mongodb.ConnectionString;
import com.mongodb.MongoBulkWriteException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.InsertManyOptions;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Appends attempt events to the MongoDB collection {@code attempt_events} (spec §1.7): every runtime mutation (save-answer,
 * submit, sync) leaves one. Nothing reads them back (grading and review use attempt_answers), so they are a best-effort audit
 * trail kept out of Postgres: a MongoDB failure is logged and never fails the student's request. Idempotent by event id
 * ({@code _id}): a replayed event hits a duplicate key and is skipped. A TTL index on {@code receivedAt} is the retention.
 */
@Service
public class AttemptEventRecorder {

    static final String COLLECTION = "attempt_events";
    private static final String DEFAULT_DATABASE = "erg";
    private static final Logger log = LoggerFactory.getLogger(AttemptEventRecorder.class);
    private static final InsertManyOptions UNORDERED = new InsertManyOptions().ordered(false);
    private static final int DUPLICATE_KEY = 11000;

    /** Null when no MongoDB is configured (tests, a dev machine without it): events are then dropped. */
    private final MongoCollection<Document> collection;
    private final int retentionDays;

    @Autowired
    public AttemptEventRecorder(ObjectProvider<MongoClient> client,
            @Value("${spring.mongodb.uri:mongodb://localhost:27017/erg}") String uri,
            @Value("${erg.lms.attempt-events.retention-days:180}") int retentionDays) {
        this(collectionOf(client.getIfAvailable(), uri), retentionDays);
    }

    AttemptEventRecorder(MongoCollection<Document> collection, int retentionDays) {
        this.collection = collection;
        this.retentionDays = Math.max(30, retentionDays); // a typo must not purge recent events
    }

    private static MongoCollection<Document> collectionOf(MongoClient client, String uri) {
        if (client == null) {
            log.warn("ATTEMPT_EVENT_STORE_DISABLED no MongoDB client: attempt events are not stored");
            return null;
        }
        // A URI without a path names no database: fall back to the default database name (not a tenant).
        String database = java.util.Objects.requireNonNullElse(new ConnectionString(uri).getDatabase(), DEFAULT_DATABASE);
        return client.getDatabase(database).getCollection(COLLECTION);
    }

    // shortcut: indexes are created once at startup; if MongoDB is down then, or retention-days changes on an existing
    // index (IndexOptionsConflict), restart with MongoDB up or run collMod by hand.
    @EventListener(ApplicationReadyEvent.class)
    void ensureIndexes() {
        if (collection == null) return;
        try {
            collection.createIndex(Indexes.ascending("receivedAt"), new IndexOptions().expireAfter((long) retentionDays, TimeUnit.DAYS));
            collection.createIndex(Indexes.ascending("attemptId", "createdAt"));
        } catch (RuntimeException failure) {
            log.warn("ATTEMPT_EVENT_INDEX_FAILED {}", failure.toString());
        }
    }

    /** Records a single event; {@code eventId} null/blank generates a server id (non-replayable event). */
    public void record(
            String eventId,
            String tenantId,
            String attemptId,
            String quizId,
            String packageId,
            String type,
            String questionId,
            Object answer,
            Map<String, Object> result,
            OffsetDateTime clientCreatedAt
    ) {
        insert(List.of(newEvent(storableId(attemptId, eventId), tenantId, attemptId, quizId, packageId, type, questionId,
                answer, result, clientCreatedAt)));
    }

    private static Document newEvent(String id, String tenantId, String attemptId, String quizId, String packageId,
            String type, String questionId, Object answer, Map<String, Object> result, OffsetDateTime clientCreatedAt) {
        Date now = new Date();
        return new Document("_id", id)
                .append("attemptId", attemptId)
                .append("tenantId", tenantId)
                .append("quizId", quizId)
                .append("packageId", packageId)
                .append("type", type)
                .append("questionId", questionId)
                .append("answer", answer)
                .append("result", result)
                .append("createdAt", clientCreatedAt == null ? now : Date.from(clientCreatedAt.toInstant()))
                .append("receivedAt", now); // server clock: the TTL index counts from here, so a late offline sync is kept in full
    }

    /** Clients send "evt_" + uuid (40 chars): keep the 36-char id the Postgres table used, so already-stored events still dedupe. */
    static String storableId(String attemptId, String eventId) {
        if (eventId == null || eventId.isBlank()) return IdGenerator.newId();
        String id = eventId.trim();
        return id.length() <= 36 ? id : UUID.nameUUIDFromBytes((attemptId + ":" + id).getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** Audit events only: a hand-in must never fail on them, so the excess of an oversized batch is dropped, not rejected. */
    static final int MAX_CLIENT_EVENTS = 500;

    /**
     * Records a batch of client events (from a draft/sync payload) in one round trip, each idempotent by its own id.
     * At most {@link #MAX_CLIENT_EVENTS} are accepted: the newest ones win.
     */
    @SuppressWarnings("unchecked")
    public void recordClientBatch(String tenantId, String attemptId, String quizId, String packageId, List<Map<String, Object>> events) {
        if (events == null || events.isEmpty()) {
            return;
        }
        List<Map<String, Object>> accepted = events.size() > MAX_CLIENT_EVENTS
                ? events.subList(events.size() - MAX_CLIENT_EVENTS, events.size()) : events;
        Map<String, Document> byId = new LinkedHashMap<>(); // a duplicate id inside the batch counts once
        for (Map<String, Object> raw : accepted) {
            if (raw == null) {
                continue;
            }
            String type = string(raw.getOrDefault("type", "client_event"));
            Map<String, Object> result = raw.get("result") instanceof Map<?, ?> map
                    ? (Map<String, Object>) map
                    : null;
            String id = storableId(attemptId, string(raw.get("id")));
            byId.putIfAbsent(id, newEvent(id, tenantId, attemptId, quizId, packageId, type, string(raw.get("questionId")),
                    raw.get("answer"), result, parseTime(raw.get("createdAt"))));
        }
        insert(new ArrayList<>(byId.values()));
    }

    /** Unordered, so one replayed id (duplicate key) does not stop the fresh events after it. Never throws. */
    private void insert(List<Document> events) {
        if (collection == null || events.isEmpty()) {
            return;
        }
        try {
            collection.insertMany(events, UNORDERED);
        } catch (MongoBulkWriteException failure) {
            if (failure.getWriteErrors().stream().anyMatch(error -> error.getCode() != DUPLICATE_KEY)) {
                log.warn("ATTEMPT_EVENT_STORE_FAILED events={} {}", events.size(), failure.toString());
            }
        } catch (RuntimeException failure) {
            log.warn("ATTEMPT_EVENT_STORE_FAILED events={} {}", events.size(), failure.toString());
        }
    }

    private OffsetDateTime parseTime(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value.toString());
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private String string(Object value) {
        return value == null ? null : value.toString();
    }
}
