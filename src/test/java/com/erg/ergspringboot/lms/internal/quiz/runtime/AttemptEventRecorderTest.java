package com.erg.ergspringboot.lms.internal.quiz.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.MongoBulkWriteException;
import com.mongodb.MongoTimeoutException;
import com.mongodb.ServerAddress;
import com.mongodb.bulk.BulkWriteError;
import com.mongodb.bulk.BulkWriteResult;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.InsertManyOptions;
import java.time.OffsetDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bson.BsonDocument;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AttemptEventRecorderTest {

    @Test
    void clientEventIdLongerThan36CharsIsStoredUnderAStableUuid() {
        MongoCollection<Document> collection = collection();
        AttemptEventRecorder recorder = new AttemptEventRecorder(collection, 180);
        String clientId = "evt_0b8f4c1e-6f0a-4f43-9d55-2f2d6a8c1b11";

        recorder.recordClientBatch("erg", "attempt-1", "quiz-1", null, List.of(Map.of("id", clientId, "type", "answer_graded")));

        List<Document> saved = inserted(collection);
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getString("_id")).hasSize(36).isEqualTo(AttemptEventRecorder.storableId("attempt-1", clientId));
        assertThat(AttemptEventRecorder.storableId("attempt-1", "short-id")).isEqualTo("short-id");
        assertThat(AttemptEventRecorder.storableId("attempt-2", clientId)).isNotEqualTo(saved.get(0).getString("_id"));
    }

    @Test
    void aBatchGoesInOneUnorderedInsertWithDuplicateIdsCountedOnceAndReplaysTolerated() {
        MongoCollection<Document> collection = collection();
        AttemptEventRecorder recorder = new AttemptEventRecorder(collection, 180);
        // evt-1 was stored by an earlier sync: MongoDB reports a duplicate key for it and inserts the rest.
        when(collection.insertMany(anyList(), any(InsertManyOptions.class))).thenThrow(new MongoBulkWriteException(
                BulkWriteResult.unacknowledged(), List.of(new BulkWriteError(11000, "dup", new BsonDocument(), 0)), null,
                new ServerAddress(), Set.of()));

        assertThatCode(() -> recorder.recordClientBatch("erg", "attempt-1", "quiz-1", null, List.of(
                Map.of("id", "evt-1"), Map.of("id", "evt-2"), Map.of("id", "evt-2"), Map.of("id", "evt-3", "type", "x"))))
                .doesNotThrowAnyException();

        ArgumentCaptor<InsertManyOptions> options = ArgumentCaptor.forClass(InsertManyOptions.class);
        verify(collection).insertMany(anyList(), options.capture());
        assertThat(options.getValue().isOrdered()).as("a duplicate must not stop the events after it").isFalse();
        assertThat(inserted(collection)).extracting(event -> event.getString("_id")).containsExactly("evt-1", "evt-2", "evt-3");
    }

    @Test
    void anOversizedBatchKeepsTheNewestEventsAndNeverRejects() {
        MongoCollection<Document> collection = collection();
        AttemptEventRecorder recorder = new AttemptEventRecorder(collection, 180);
        List<Map<String, Object>> events = new java.util.ArrayList<>();
        for (int i = 0; i < AttemptEventRecorder.MAX_CLIENT_EVENTS + 20; i++) events.add(Map.of("id", "evt-" + i));

        recorder.recordClientBatch("erg", "attempt-1", "quiz-1", null, events);

        List<Document> saved = inserted(collection);
        assertThat(saved).hasSize(AttemptEventRecorder.MAX_CLIENT_EVENTS);
        assertThat(saved.get(0).getString("_id")).isEqualTo("evt-20");
        assertThat(saved.get(saved.size() - 1).getString("_id")).isEqualTo("evt-" + (AttemptEventRecorder.MAX_CLIENT_EVENTS + 19));
    }

    @Test
    void aServerEventCarriesItsFieldsAndBsonDatesForTheTtlIndex() {
        MongoCollection<Document> collection = collection();
        AttemptEventRecorder recorder = new AttemptEventRecorder(collection, 180);
        OffsetDateTime clientTime = OffsetDateTime.parse("2026-12-01T08:00:00+07:00");

        recorder.record(null, "erg", "attempt-1", "quiz-1", "pkg-1", "attempt_submitted", "q-1", Map.of("a.b", 1), Map.of("score", 5), clientTime);

        Document event = inserted(collection).get(0);
        assertThat(event.getString("_id")).isNotBlank();
        assertThat(event).containsEntry("attemptId", "attempt-1").containsEntry("tenantId", "erg").containsEntry("quizId", "quiz-1")
                .containsEntry("packageId", "pkg-1").containsEntry("type", "attempt_submitted").containsEntry("questionId", "q-1")
                .containsEntry("answer", Map.of("a.b", 1)).containsEntry("result", Map.of("score", 5));
        assertThat(event.getDate("createdAt")).isEqualTo(Date.from(clientTime.toInstant()));
        assertThat(event.get("receivedAt")).isInstanceOf(Date.class);
    }

    @Test
    void aMongoOutageOrNoMongoAtAllNeverFailsTheAttempt() {
        MongoCollection<Document> down = collection();
        when(down.insertMany(anyList(), any(InsertManyOptions.class))).thenThrow(new MongoTimeoutException("no server"));

        assertThatCode(() -> new AttemptEventRecorder(down, 180)
                .record("evt-1", "erg", "attempt-1", "quiz-1", null, "answer", null, null, Map.of(), null)).doesNotThrowAnyException();
        AttemptEventRecorder unconfigured = new AttemptEventRecorder(null, 180);
        assertThatCode(() -> {
            unconfigured.ensureIndexes();
            unconfigured.record(null, "erg", "attempt-1", "quiz-1", null, "attempt_submitted", null, null, Map.of(), null);
            unconfigured.recordClientBatch("erg", "attempt-1", "quiz-1", null, List.of(Map.of("id", "evt-1")));
        }).doesNotThrowAnyException();
    }

    @SuppressWarnings("unchecked")
    private static MongoCollection<Document> collection() {
        return mock(MongoCollection.class);
    }

    @SuppressWarnings("unchecked")
    private static List<Document> inserted(MongoCollection<Document> collection) {
        ArgumentCaptor<List<Document>> batch = ArgumentCaptor.forClass(List.class);
        verify(collection).insertMany(batch.capture(), any(InsertManyOptions.class));
        return batch.getValue();
    }
}
