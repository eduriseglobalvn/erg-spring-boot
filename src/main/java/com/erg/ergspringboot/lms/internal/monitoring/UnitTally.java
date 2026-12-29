package com.erg.ergspringboot.lms.internal.monitoring;

import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorNow;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorTier;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorTopicCount;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorUnit;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorWeek;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.Roll;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.School;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.SchoolClass;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.StudentTopic;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Adds students, lessons and classes up into one school or class. */
final class UnitTally {

    /** From this many periods behind its plan a class is far behind. */
    static final int FAR_BEHIND = 3;
    private static final MonitorTopicCount NO_TOPIC = new MonitorTopicCount(0, 0, 0, 0);

    private static final class Week {
        int assigned, done, good, weak, scored, tasks, onTime, late, practiceCount, testCount, turns, excused, absent, lessons, reported, watch;
        double scoreSum, practiceSum, testSum;

        MonitorWeek toDto() {
            return new MonitorWeek(assigned, done, good, weak, scoreSum, scored, tasks, onTime, late, practiceSum, practiceCount,
                    testSum, testCount, turns, excused, absent, lessons, reported, watch);
        }
    }

    private final List<Week> weeks = new ArrayList<>();
    private final Map<String, Integer> tiers = new TreeMap<>();
    private MonitorTopicCount[] topics;
    private int students, left, joined, absentOften, idle, lowScore, watch;
    private int classes, withTeacher, assignments, withoutWork, unmarked, questions, onPace, slightlyBehind, farBehind;
    private Integer periodsBehind;

    UnitTally(int shown) {
        for (int w = 0; w < shown; w++) weeks.add(new Week());
    }

    int students() {
        return students;
    }

    /** {@code lead}: weeks read before the first shown one. A student who left inside the window only counts as left. */
    void student(Roll student, StudentSigns s, int lead, String tier, LocalDate from, LocalDate to) {
        if (student.left()) {
            if (!student.leftOn().isBefore(from)) left++;
            return;
        }
        students++;
        if (!student.joinedOn().isBefore(from) && !student.joinedOn().isAfter(to)) joined++;
        if (tier != null) tiers.merge(tier, 1, Integer::sum);
        for (int w = 0; w < weeks.size(); w++) week(weeks.get(w), s, w + lead);
        int last = weeks.size() + lead - 1;
        if (s.absentOften(last)) absentOften++;
        if (s.idle(last)) idle++;
        if (s.lowScore(last)) lowScore++;
        if (s.needsAttention(last)) watch++;
    }

    private static void week(Week week, StudentSigns s, int w) {
        week.turns += s.turns[w];
        week.excused += s.excused[w];
        week.absent += s.absent[w];
        if (s.needsAttention(w)) week.watch++;
        if (s.given[w] == 0) return;
        week.assigned++;
        week.tasks += s.given[w];
        week.onTime += s.onTime[w];
        week.late += s.late[w];
        week.practiceSum += s.practiceSum[w];
        week.practiceCount += s.practiceCount[w];
        week.testSum += s.testSum[w];
        week.testCount += s.testCount[w];
        if (s.done[w] > 0) week.done++;
        Double average = s.average(w);
        if (average == null) return;
        week.scoreSum += average;
        week.scored++;
        if (average >= StudentSigns.GOOD_PERCENT) week.good++;
        else if (average < StudentSigns.WEAK_PERCENT) week.weak++;
    }

    void lesson(int week, boolean reportedOnTime, boolean withoutAttendance) {
        weeks.get(week).lessons++;
        if (reportedOnTime) weeks.get(week).reported++;
        if (withoutAttendance) unmarked++;
    }

    /** {@code behind} null: the class has no confirmed class log in the window, so its pace is unknown. */
    void schoolClass(SchoolClass c, int given, int openQuestions, Integer behind) {
        classes++;
        if (c.withTeacher()) withTeacher++;
        assignments += given;
        if (given == 0) withoutWork++;
        questions += openQuestions;
        if (behind == null) return;
        periodsBehind = periodsBehind == null ? behind : Integer.valueOf(Math.max(periodsBehind, behind));
        if (behind == 0) onPace++;
        else if (behind < FAR_BEHIND) slightlyBehind++;
        else farBehind++;
    }

    void topic(int index, int size, StudentTopic row) {
        if (topics == null) {
            topics = new MonitorTopicCount[size];
            java.util.Arrays.fill(topics, NO_TOPIC);
        }
        MonitorTopicCount had = topics[index];
        boolean good = row.percent() != null && row.percent() >= StudentSigns.GOOD_PERCENT;
        boolean weak = row.percent() != null && row.percent() < StudentSigns.WEAK_PERCENT;
        topics[index] = new MonitorTopicCount(had.assigned() + 1, had.done() + (row.done() ? 1 : 0),
                had.good() + (good ? 1 : 0), had.weak() + (weak ? 1 : 0));
    }

    MonitorWeek lastWeek() {
        return weeks.getLast().toDto();
    }

    MonitorUnit unit(String id, String name, School school, int topicCount) {
        List<MonitorTopicCount> perTopic = topics == null ? Collections.nCopies(topicCount, NO_TOPIC) : List.of(topics);
        return new MonitorUnit(id, name, school.id(), school.district(), school.type(), classes, students, withTeacher,
                weeks.stream().map(Week::toDto).toList(), perTopic,
                tiers.entrySet().stream().map(e -> new MonitorTier(e.getKey(), e.getValue())).toList(),
                new MonitorNow(left, joined, absentOften, idle, lowScore, watch, assignments, withoutWork, unmarked, questions,
                        onPace, slightlyBehind, farBehind, periodsBehind));
    }
}
