package com.erg.ergspringboot.lms.internal.attempt;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What one student did on one attempt, as the teacher's live view counts it. Each transition changes the counters
 * and queues log entries in {@link #added}; {@link AttemptActivityStore} persists both. A tab leave is counted when
 * the student comes back (so its duration is known); a hide that ends with the page closing is a close, not a leave.
 */
public final class AttemptActivity {

    static final int MAX_MARKS = 1_000;

    public int opens() { return opens; }
    public int tabLeaves() { return tabLeaves; }
    public long awayMs() { return awayMs; }
    public Instant lastOpenedAt() { return lastOpenedAt; }
    public Instant lastClosedAt() { return lastClosedAt; }
    public Instant hiddenSince() { return hiddenSince; }
    public Instant handedInAt() { return handedInAt; }
    public List<Map<String, Object>> log() { return log; }
    /** Visible-tab time per runtime question id, including the question on screen up to {@code now}. */
    public Map<String, Long> questionMs(Instant now) {
        Map<String, Long> out = new LinkedHashMap<>(questionMs);
        if (focusQuestion != null && focusSince != null) out.merge(focusQuestion, elapsed(focusSince, now), Long::sum);
        return out;
    }
    public String device() { return device; }
    /** Anti-cheat counters from the hand-in, by name; null before the student submits (or from an old player). */
    public Map<String, Integer> integrity() { return integrity; }

    final String attemptId;
    final String tenantId;
    final String assignmentId;
    final String studentId;
    int opens;
    int tabLeaves;
    long awayMs;
    String lastOpenId;
    Instant lastOpenedAt;
    Instant lastClosedAt;
    Instant hiddenSince;
    Instant handedInAt;
    String lastMarks;
    /** Runtime question id on screen, and since when it is counted (null while the tab is hidden or closed). */
    String focusQuestion;
    Instant focusSince;
    Map<String, Long> questionMs = new LinkedHashMap<>();
    String device;
    Map<String, Integer> integrity;
    /** Stored log, oldest first; only filled when the teacher reads one student's detail. */
    List<Map<String, Object>> log = List.of();
    final List<Map<String, Object>> added = new ArrayList<>();

    AttemptActivity(String attemptId, String tenantId, String assignmentId, String studentId) {
        this.attemptId = attemptId;
        this.tenantId = tenantId;
        this.assignmentId = assignmentId;
        this.studentId = studentId;
    }

    /**
     * The player subscribed. {@code openId} is fixed for one page load, so a re-subscribe after a dropped socket is
     * not a new open (null from an old player: every join counts). Coming back with the tab visible ends a leave
     * that a dropped socket interrupted.
     */
    void opened(String openId, boolean hidden, Instant now) {
        opened(openId, hidden, null, now);
    }

    /** {@code device}: phone, tablet or desktop from the player's hint, logged on the open (never the raw user agent). */
    void opened(String openId, boolean hidden, String device, Instant now) {
        String id = openId == null ? "" : openId;
        if (id.isEmpty() || !Objects.equals(id, lastOpenId)) {
            opens++;
            lastOpenId = id.isEmpty() ? null : id;
            lastOpenedAt = now;
            hiddenSince = null;
            stopClock(now);
            if (device != null) this.device = device;
            Map<String, Object> entry = add("open", now, null, null);
            if (device != null) entry.put("d", device);
        } else if (!hidden) {
            returned(now);
        }
        if (hidden) hide(now);
    }

    void visibility(boolean hidden, Instant now) {
        if (hidden) hide(now);
        else returned(now);
    }

    /** {@code leaving}: the page said goodbye (pagehide); otherwise the socket just dropped and a leave may go on. */
    void closed(boolean leaving, Instant now) {
        stopClock(now);
        lastClosedAt = now;
        if (leaving) hiddenSince = null;
        add(leaving ? "close" : "drop", now, null, null);
    }

    /** Logs each question whose mark changed to an answer; {@code marks} is one character per question (c/w/p/-). */
    boolean answered(String marks, Instant now) {
        if (marks == null) return false;
        String next = marks.length() > MAX_MARKS ? marks.substring(0, MAX_MARKS) : marks;
        if (next.equals(lastMarks)) return false;
        String before = lastMarks == null ? "" : lastMarks;
        for (int i = 0; i < next.length(); i++) {
            char mark = next.charAt(i);
            char old = i < before.length() ? before.charAt(i) : '-';
            if (mark != '-' && mark != old) add("answer", now, i + 1, String.valueOf(mark));
        }
        lastMarks = next;
        return true;
    }

    boolean handedIn(Instant now) {
        if (handedInAt != null) return false;
        handedInAt = now;
        hiddenSince = null;
        stopClock(now);
        focusQuestion = null;
        add("submit", now, null, null);
        return true;
    }

    /** The student moved to another question; false when it is the one already counted. */
    boolean focused(String questionId, boolean hidden, Instant now) {
        if (questionId == null || handedInAt != null) return false;
        boolean same = questionId.equals(focusQuestion) && (hidden || focusSince != null);
        if (same) return false;
        stopClock(now);
        focusQuestion = questionId;
        focusSince = hidden ? null : now;
        return true;
    }

    private void stopClock(Instant now) {
        if (focusQuestion != null && focusSince != null) questionMs.merge(focusQuestion, elapsed(focusSince, now), Long::sum);
        focusSince = null;
    }

    private static long elapsed(Instant from, Instant to) {
        return Math.max(0, to.toEpochMilli() - from.toEpochMilli());
    }

    private void hide(Instant now) {
        stopClock(now);
        if (hiddenSince != null) return;
        hiddenSince = now;
        add("hide", now, null, null);
    }

    private void returned(Instant now) {
        if (focusQuestion != null && focusSince == null && handedInAt == null) focusSince = now;
        if (hiddenSince == null) return;
        long ms = Math.max(0, now.toEpochMilli() - hiddenSince.toEpochMilli());
        tabLeaves++;
        awayMs += ms;
        hiddenSince = null;
        add("back", now, null, null).put("ms", ms);
    }

    private Map<String, Object> add(String type, Instant now, Integer question, String mark) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("t", type);
        entry.put("at", now.toString());
        if (question != null) entry.put("q", question);
        if (mark != null) entry.put("m", mark);
        added.add(entry);
        return entry;
    }
}
