package com.erg.ergspringboot.lms.internal.attempt;

import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * {@code lms_attempt_activity}: one row per attempt, survives a restart. Every change runs in its own transaction
 * with the row locked, so it never joins (or can abort) the student's own request, and two sockets of the same
 * student cannot lose an update. The log keeps the newest {@value #MAX_LOG} entries.
 */
@Component
public class AttemptActivityStore {

    static final int MAX_LOG = 300;
    private static final Logger log = LoggerFactory.getLogger(AttemptActivityStore.class);
    private static final String COLUMNS = "attempt_id, tenant_id, assignment_id, student_id, opens, tab_leaves, away_ms, "
            + "last_open_id, last_opened_at, last_closed_at, hidden_since, handed_in_at, last_marks, "
            + "question_ms::text as question_ms_json, focus_question, focus_since, device, integrity::text as integrity_json";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final ObjectMapper mapper;

    @Autowired
    public AttemptActivityStore(JdbcTemplate jdbc,
                                @Qualifier("postgresTransactionManager") PlatformTransactionManager transactions,
                                ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.transaction = transactions == null ? null : new TransactionTemplate(transactions);
        if (transaction != null) transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.mapper = mapper;
    }

    /** Applies {@code change} to the attempt's activity and saves it; empty when the write failed (never throws). */
    public Optional<AttemptActivity> record(Attempt attempt, Consumer<AttemptActivity> change) {
        // Self-study attempts have no assignment: no teacher screen reads them and the column is not null.
        if (attempt == null || attempt.getId() == null || attempt.getTenantId() == null
                || attempt.getAssignmentId() == null) return Optional.empty();
        try (TenantContext.Scope ignored = TenantContext.scope(
                TenantContext.of(attempt.getTenantId(), attempt.getStudentId(), "lms"))) {
            return Optional.ofNullable(transaction.execute(status -> {
                jdbc.update("insert into lms_attempt_activity (attempt_id, tenant_id, assignment_id, student_id, updated_at) "
                                + "values (?, ?, ?, ?, now()) on conflict (attempt_id) do nothing",
                        attempt.getId(), attempt.getTenantId(), attempt.getAssignmentId(), attempt.getStudentId());
                AttemptActivity activity = jdbc.queryForObject("select " + COLUMNS
                        + " from lms_attempt_activity where attempt_id = ? for update", this::activity, attempt.getId());
                change.accept(activity);
                save(activity);
                return activity;
            }));
        } catch (RuntimeException failure) {
            // Activity is a teacher aid: losing one entry must never fail the student's exam.
            log.warn("Attempt activity for {} not saved: {}", attempt.getId(), failure.toString());
            return Optional.empty();
        }
    }

    /** Counters of every attempt of an assignment, without logs, keyed by attempt id. Needs the tenant installed. */
    public Map<String, AttemptActivity> byAssignment(String tenantId, String assignmentId) {
        Map<String, AttemptActivity> result = new LinkedHashMap<>();
        jdbc.query("select " + COLUMNS + " from lms_attempt_activity where tenant_id = ? and assignment_id = ?",
                rs -> {
                    AttemptActivity activity = activity(rs, 0);
                    result.put(activity.attemptId, activity);
                }, tenantId, assignmentId);
        return result;
    }

    /** One attempt with its log, oldest entry first. Needs the tenant installed. */
    public Optional<AttemptActivity> withLog(String tenantId, String attemptId) {
        return jdbc.query("select " + COLUMNS + ", log::text as log_json from lms_attempt_activity "
                + "where tenant_id = ? and attempt_id = ?", (rs, row) -> {
                    AttemptActivity activity = activity(rs, row);
                    activity.log = mapper.readValue(rs.getString("log_json"), new TypeReference<List<Map<String, Object>>>() { });
                    return activity;
                }, tenantId, attemptId).stream().findFirst();
    }

    private void save(AttemptActivity a) {
        String added = mapper.writeValueAsString(a.added);
        // Appends the new entries, then keeps the newest MAX_LOG by position.
        jdbc.update("update lms_attempt_activity set opens = ?, tab_leaves = ?, away_ms = ?, last_open_id = ?, "
                        + "last_opened_at = ?, last_closed_at = ?, hidden_since = ?, handed_in_at = ?, last_marks = ?, "
                        + "question_ms = cast(? as jsonb), focus_question = ?, focus_since = ?, device = ?, integrity = cast(? as jsonb), "
                        + "log = (select coalesce(jsonb_agg(e order by n), '[]'::jsonb) from ("
                        + "  select e, n from jsonb_array_elements(log || cast(? as jsonb)) with ordinality as x(e, n)"
                        + "  order by n desc limit " + MAX_LOG + ") kept), updated_at = now() where attempt_id = ?",
                a.opens, a.tabLeaves, a.awayMs, a.lastOpenId, time(a.lastOpenedAt), time(a.lastClosedAt),
                time(a.hiddenSince), time(a.handedInAt), a.lastMarks, mapper.writeValueAsString(a.questionMs),
                a.focusQuestion, time(a.focusSince), a.device,
                a.integrity == null ? null : mapper.writeValueAsString(a.integrity), added, a.attemptId);
        a.added.clear();
    }

    private AttemptActivity activity(ResultSet rs, int row) throws SQLException {
        AttemptActivity a = new AttemptActivity(rs.getString("attempt_id"), rs.getString("tenant_id"),
                rs.getString("assignment_id"), rs.getString("student_id"));
        a.opens = rs.getInt("opens");
        a.tabLeaves = rs.getInt("tab_leaves");
        a.awayMs = rs.getLong("away_ms");
        a.lastOpenId = rs.getString("last_open_id");
        a.lastOpenedAt = instant(rs.getTimestamp("last_opened_at"));
        a.lastClosedAt = instant(rs.getTimestamp("last_closed_at"));
        a.hiddenSince = instant(rs.getTimestamp("hidden_since"));
        a.handedInAt = instant(rs.getTimestamp("handed_in_at"));
        a.lastMarks = rs.getString("last_marks");
        String questionMs = rs.getString("question_ms_json");
        if (questionMs != null) a.questionMs = new LinkedHashMap<>(mapper.readValue(questionMs, new TypeReference<Map<String, Long>>() { }));
        a.focusQuestion = rs.getString("focus_question");
        a.focusSince = instant(rs.getTimestamp("focus_since"));
        a.device = rs.getString("device");
        // Read back, or the next write of this row would blank the hand-in's counters.
        String integrity = rs.getString("integrity_json");
        if (integrity != null) a.integrity = new LinkedHashMap<>(mapper.readValue(integrity, new TypeReference<Map<String, Integer>>() { }));
        return a;
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime time(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}
