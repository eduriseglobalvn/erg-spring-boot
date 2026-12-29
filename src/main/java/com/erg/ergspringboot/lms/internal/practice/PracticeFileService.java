package com.erg.ergspringboot.lms.internal.practice;

import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.instant;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.iso;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.range;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.text;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.timestamp;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeExam;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.storage.LocalPrivateObjectStorage;
import com.erg.ergspringboot.platform.storage.PrivateObjectStorage;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Exam packages and handed-in documents of the desktop app. Both are opaque zips: only their size and signature are checked here,
 * the app checks what is inside before it unpacks anything. The object store is never called inside a database transaction,
 * so a slow transfer holds no connection.
 * shortcut: whole files pass through memory and nothing is ever purged; use presigned downloads and a retention job when classes
 * start tests together with large packages.
 */
@Service
public class PracticeFileService {

    /** nginx takes at most 32 MB. */
    static final int MAX_PACKAGE = 25 << 20;
    static final int MAX_WORK = MAX_PACKAGE;
    private static final Pattern EXAM_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,99}");
    private static final Logger log = LoggerFactory.getLogger(PracticeFileService.class);

    private final JdbcTemplate jdbc;
    private final PrivateObjectStorage storage;
    private final PracticeAssignmentService assignments;
    private final PracticeAttemptService attempts;
    private final TransactionTemplate transaction;

    PracticeFileService(JdbcTemplate jdbc, PrivateObjectStorage storage, PracticeAssignmentService assignments, PracticeAttemptService attempts,
                        @Qualifier("postgresTransactionManager") PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.assignments = assignments;
        this.attempts = attempts;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Every exam on the LMS of this tenant, newest first. */
    public List<PracticeExam> exams(UserAccessContext access) {
        return transaction.execute(status -> jdbc.query("""
                select exam_id, version, title, course, app, minutes, task_count, pass_score, size_bytes, uploaded_at
                from lms_practice_packages where tenant_id = ? order by uploaded_at desc, exam_id
                """, (rs, i) -> new PracticeExam(rs.getString("exam_id"), rs.getString("version"), rs.getString("title"), rs.getString("course"),
                rs.getString("app"), rs.getInt("minutes"), rs.getInt("task_count"), rs.getInt("pass_score"), rs.getLong("size_bytes"),
                iso(instant(rs.getTimestamp("uploaded_at")))), access.tenantId()));
    }

    /** Stores an exam, or replaces it: classes that were given it get the new version the next time they start. */
    public PracticeExam publish(UserAccessContext access, String examId, String title, String course, String app, Integer minutes,
                                Integer taskCount, Integer passScore, byte[] body) {
        if (!EXAM_ID.matcher(examId).matches()) throw new BadRequestException("examId may only hold letters, digits, - and _");
        String name = text(title, "title", 240);
        String group = text(course, "course", 120);
        if (app == null || !PracticeAssignmentService.APPS.contains(app)) throw new BadRequestException("app must be word, excel or powerpoint");
        int limit = range(minutes, 1, 600, "minutes");
        int tasks = range(taskCount, 1, PracticeAttemptService.MAX_TASKS, "taskCount");
        int pass = range(passScore, 0, PracticeAttemptService.MAX_SCORE, "passScore");
        requireZip(body, MAX_PACKAGE);
        String version = sha256(body);
        String key = LocalPrivateObjectStorage.PRACTICE_PREFIX + "exams/" + UUID.randomUUID() + ".zip";
        Instant now = Instant.now();
        storage.put(key, body, "application/zip");
        String previous;
        try {
            previous = transaction.execute(status -> {
                // One publish of an exam at a time, so the replaced object is known and is deleted exactly once.
                jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, "lms-practice-exam:" + access.tenantId() + ":" + examId);
                List<String> old = jdbc.queryForList("select storage_key from lms_practice_packages where tenant_id = ? and exam_id = ?",
                        String.class, access.tenantId(), examId);
                jdbc.update("""
                        insert into lms_practice_packages (tenant_id, exam_id, version, title, course, app, minutes, task_count, pass_score, size_bytes,
                            storage_key, uploaded_by, uploaded_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (tenant_id, exam_id) do update set version = excluded.version, title = excluded.title, course = excluded.course,
                            app = excluded.app, minutes = excluded.minutes, task_count = excluded.task_count, pass_score = excluded.pass_score,
                            size_bytes = excluded.size_bytes,
                            storage_key = excluded.storage_key, uploaded_by = excluded.uploaded_by, uploaded_at = excluded.uploaded_at
                        """, access.tenantId(), examId, version, name, group, app, limit, tasks, pass,
                        (long) body.length, key, access.userId(), timestamp(now));
                return old.isEmpty() ? null : old.getFirst();
            });
        } catch (RuntimeException failed) {
            discard(key);
            throw failed;
        }
        if (previous != null) discard(previous);
        return new PracticeExam(examId, version, name, group, app, limit, tasks, pass, body.length, iso(now));
    }

    /** The package of an assignment, for a student who may start it now. */
    public byte[] packageFor(UserAccessContext access, String assignmentId) {
        String examId = attempts.startable(access, assignmentId);
        List<String> keys = transaction.execute(status -> jdbc.queryForList(
                "select storage_key from lms_practice_packages where tenant_id = ? and exam_id = ?", String.class, access.tenantId(), examId));
        return bytes(keys, "the exam of this assignment is not on the LMS");
    }

    /** Keeps the finished documents of the caller's own hand-in. Sent again: the first ones stay. */
    public void storeWork(UserAccessContext access, String assignmentId, String clientAttemptId, byte[] body) {
        requireZip(body, MAX_WORK);
        String attemptId = attempts.own(access, assignmentId, clientAttemptId);
        String key = LocalPrivateObjectStorage.PRACTICE_PREFIX + "work/" + UUID.randomUUID() + ".zip";
        storage.put(key, body, "application/zip");
        Integer stored;
        try {
            stored = transaction.execute(status -> jdbc.update(
                    "update lms_practice_attempts set file_key = ?, file_size = ? where tenant_id = ? and id = ? and file_key is null",
                    key, (long) body.length, access.tenantId(), attemptId));
        } catch (RuntimeException failed) {
            discard(key);
            throw failed;
        }
        if (stored == null || stored == 0) discard(key);
    }

    /** What a student handed in, for a teacher of the class. */
    public byte[] work(UserAccessContext access, String assignmentId, String attemptId) {
        assignments.requireManaged(access, assignmentId);
        List<String> keys = transaction.execute(status -> jdbc.queryForList(
                "select file_key from lms_practice_attempts where tenant_id = ? and assignment_id = ? and id = ? and file_key is not null",
                String.class, access.tenantId(), assignmentId, attemptId));
        return bytes(keys, "no documents were sent with this hand-in");
    }

    private byte[] bytes(List<String> keys, String missing) {
        if (keys == null || keys.isEmpty()) throw new ResourceNotFoundException(missing);
        return storage.get(keys.getFirst()).orElseThrow(() -> new ResourceNotFoundException(missing));
    }

    private static void requireZip(byte[] body, int max) {
        if (body == null || body.length < 4 || body[0] != 'P' || body[1] != 'K' || body[2] != 3 || body[3] != 4) {
            throw new BadRequestException("the body must be a zip file");
        }
        if (body.length > max) throw new BadRequestException("the file must be at most " + (max >> 20) + " MB");
    }

    private void discard(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException ex) {
            log.warn("Discarding a practice file failed: {}", ex.getClass().getSimpleName());
        }
    }

    private static String sha256(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
