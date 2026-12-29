package com.erg.ergspringboot.lms.internal.monitoring;

/**
 * The weeks of one student and the three warning signs read from them. A student needs attention with two signs or more.
 * The thresholds are the proposal shown to the owner on 29/12/2026; change them here, the screen reads them from the answer.
 */
final class StudentSigns {

    static final int GOOD_PERCENT = 80;
    static final int WEAK_PERCENT = 50;
    static final int ABSENCE_PERCENT = 10;
    /** One sick day in four weeks is over 10% of eight lessons, so a single absence never counts. */
    static final int ABSENCE_MINIMUM = 2;
    static final int IDLE_WEEKS = 2;
    static final int SIGNS_NEEDED = 2;
    /** Each sign looks at the four weeks that end with the week asked for. */
    static final int WINDOW = 4;

    final int[] given;
    final int[] done;
    final int[] onTime;
    final int[] late;
    final double[] practiceSum;
    final int[] practiceCount;
    final double[] testSum;
    final int[] testCount;
    final int[] turns;
    final int[] excused;
    final int[] absent;

    StudentSigns(int weeks) {
        given = new int[weeks];
        done = new int[weeks];
        onTime = new int[weeks];
        late = new int[weeks];
        practiceSum = new double[weeks];
        practiceCount = new int[weeks];
        testSum = new double[weeks];
        testCount = new int[weeks];
        turns = new int[weeks];
        excused = new int[weeks];
        absent = new int[weeks];
    }

    /** Mean percent of the work of one week, or null when nothing handed in has a score. */
    Double average(int week) {
        return average(week, week);
    }

    /** Mean percent over the window that ends with {@code week}. */
    Double recentAverage(int week) {
        return average(Math.max(0, week - WINDOW + 1), week);
    }

    private Double average(int from, int to) {
        double sum = 0;
        int count = 0;
        for (int w = from; w <= to; w++) {
            sum += practiceSum[w] + testSum[w];
            count += practiceCount[w] + testCount[w];
        }
        return count == 0 ? null : sum / count;
    }

    /** Share of missed lessons over the window, excused or not; null without attendance. */
    Double absencePercent(int week) {
        int all = 0;
        for (int w = Math.max(0, week - WINDOW + 1); w <= week; w++) all += turns[w];
        return all == 0 ? null : missed(week) * 100.0 / all;
    }

    private int missed(int week) {
        int missed = 0;
        for (int w = Math.max(0, week - WINDOW + 1); w <= week; w++) missed += excused[w] + absent[w];
        return missed;
    }

    /** Latest weeks in a row with work due and nothing handed in; a week without work neither counts nor breaks the row. */
    int idleWeeks(int week) {
        int idle = 0;
        for (int w = week; w > week - WINDOW && w >= 0; w--) {
            if (given[w] == 0) continue;
            if (done[w] > 0) break;
            idle++;
        }
        return idle;
    }

    boolean absentOften(int week) {
        Double percent = absencePercent(week);
        return percent != null && percent >= ABSENCE_PERCENT && missed(week) >= ABSENCE_MINIMUM;
    }

    boolean idle(int week) {
        return idleWeeks(week) >= IDLE_WEEKS;
    }

    boolean lowScore(int week) {
        Double average = recentAverage(week);
        return average != null && average < WEAK_PERCENT;
    }

    int signs(int week) {
        return (absentOften(week) ? 1 : 0) + (idle(week) ? 1 : 0) + (lowScore(week) ? 1 : 0);
    }

    boolean needsAttention(int week) {
        return signs(week) >= SIGNS_NEEDED;
    }
}
