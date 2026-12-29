package com.erg.ergspringboot.lms.internal.monitoring;

import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.Due;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.Roll;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.StudentTopic;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Matches the work handed out with the work handed in, for every student. This is done here and not in SQL on purpose: the
 * join is over a window computed on the fly, PostgreSQL guesses one row for it, and the plan it then picks took minutes.
 */
final class WorkLedger {

    /** The hand-ins of one student on one assignment. */
    private static final class Handed {
        private long firstAt = Long.MAX_VALUE;
        private long latestAt = Long.MIN_VALUE;
        private Double latest;
        private Double best;

        void add(long at, Double percent) {
            firstAt = Math.min(firstAt, at);
            if (percent != null && (best == null || percent > best)) best = percent;
            if (at > latestAt || at == latestAt && percent != null && (latest == null || percent > latest)) {
                latestAt = at;
                latest = percent;
            }
        }
    }

    private static final class TopicWork {
        private boolean done;
        private double sum;
        private int scored;
    }

    private record StudentKey(String student, String topic) {}

    private final Map<String, StudentSigns> signs;
    private final int firstShown;
    private final List<Due> due;
    private final Map<String, Integer> dueIndex = new HashMap<>();
    private final Map<String, Integer> studentIndex = new HashMap<>();
    private final Map<String, List<String>> studentsByClass = new HashMap<>();
    private final Map<Long, Handed> handed = new HashMap<>();
    private final boolean[] listed;
    private final Map<StudentKey, TopicWork> topics = new HashMap<>();
    private final Map<String, String> topicNames = new HashMap<>();

    /** {@code signs} holds the students on the roll and is filled in; topics count from week {@code firstShown} on. */
    WorkLedger(List<Due> due, List<Roll> roll, Map<String, StudentSigns> signs, int firstShown) {
        this.due = due;
        this.signs = signs;
        this.firstShown = firstShown;
        this.listed = new boolean[due.size()];
        for (int i = 0; i < due.size(); i++) dueIndex.put(due.get(i).id(), i);
        for (Roll student : roll) {
            if (!signs.containsKey(student.id())) continue;
            int index = studentIndex.size();
            studentIndex.put(student.id(), index);
            if (student.classId() != null) studentsByClass.computeIfAbsent(student.classId(), k -> new ArrayList<>()).add(student.id());
        }
        // Old attempts carry the login instead of the student; an id that is both stays the student's own.
        for (Roll student : roll) {
            Integer index = studentIndex.get(student.id());
            if (index != null && student.loginId() != null) studentIndex.putIfAbsent(student.loginId(), index);
        }
    }

    /** First every hand-in, ... */
    void handedIn(String assignmentId, String studentOrLoginId, long at, Double percent) {
        Integer assignment = dueIndex.get(assignmentId);
        Integer student = studentIndex.get(studentOrLoginId);
        if (assignment != null && student != null) handed.computeIfAbsent(key(assignment, student), k -> new Handed()).add(at, percent);
    }

    /** ... then every recipient, ... */
    void givenTo(String assignmentId, String studentId) {
        Integer assignment = dueIndex.get(assignmentId);
        if (assignment == null) return;
        listed[assignment] = true;
        count(assignment, studentId);
    }

    /** ... then the class assignments without a recipient list, which are for whoever is in the class. */
    List<StudentTopic> finish() {
        for (int i = 0; i < listed.length; i++) {
            if (listed[i] || !due.get(i).wholeClass()) continue;
            for (String student : studentsByClass.getOrDefault(due.get(i).classId(), List.of())) count(i, student);
        }
        List<StudentTopic> result = new ArrayList<>(topics.size());
        topics.forEach((key, work) -> result.add(new StudentTopic(key.student(), key.topic(), topicNames.get(key.topic()),
                work.done, work.scored == 0 ? null : work.sum / work.scored)));
        return result;
    }

    private void count(int assignment, String studentId) {
        StudentSigns student = signs.get(studentId);
        if (student == null) return;
        Due work = due.get(assignment);
        int week = work.week();
        Handed hand = handed.get(key(assignment, studentIndex.get(studentId)));
        Double percent = hand == null ? null : work.test() ? hand.latest : hand.best;
        student.given[week]++;
        if (hand != null) {
            student.done[week]++;
            if (work.dueAt() == null || hand.firstAt <= work.dueAt()) student.onTime[week]++;
            else student.late[week]++;
        }
        if (percent != null && work.test()) {
            student.testSum[week] += percent;
            student.testCount[week]++;
        } else if (percent != null) {
            student.practiceSum[week] += percent;
            student.practiceCount[week]++;
        }
        if (work.topic() == null || week < firstShown) return;
        String topicKey = work.topic().trim().toLowerCase(java.util.Locale.ROOT);
        topicNames.merge(topicKey, work.topic().trim(), (a, b) -> a.compareTo(b) <= 0 ? a : b);
        TopicWork topic = topics.computeIfAbsent(new StudentKey(studentId, topicKey), k -> new TopicWork());
        topic.done |= hand != null;
        if (percent != null) {
            topic.sum += percent;
            topic.scored++;
        }
    }

    private static long key(int assignment, int student) {
        return ((long) assignment << 32) | student;
    }
}
