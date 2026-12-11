package com.erg.ergspringboot.lms.internal.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lms.persistence.Assignment;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Assignments are named after the topic, numbered "(n)" per target (owner rule 10/12/2026). */
class AssignmentReassignNamingTest {
    private static final String TOPIC = "Chủ đề 9: GS6 LV3 - Part 1 (EN)";

    @Test
    void topicNameCarriesItsTopicNumber() {
        // BUG-060: "Sáng tạo nội dung" alone did not say which Chủ đề it was.
        assertThat(AssignmentReassignNaming.topicTitle(4, "Sáng tạo nội dung")).isEqualTo("Chủ đề 4: Sáng tạo nội dung");
        assertThat(AssignmentReassignNaming.topicTitle(9, TOPIC)).isEqualTo(TOPIC);
        assertThat(AssignmentReassignNaming.topicTitle(0, "Sáng tạo nội dung")).isEqualTo("Sáng tạo nội dung");
    }

    @Test
    void firstEverAssignIsThePlainTopicName() {
        Assignment next = titled(null);

        AssignmentReassignNaming.applyNumbers(List.of(next), List.of(), TOPIC);

        assertThat(next.getTitle()).isEqualTo(TOPIC);
    }

    @Test
    void severalCopiesAtOnceAreNumberedFromOne() {
        Assignment a = titled(null);
        Assignment b = titled(null);
        Assignment c = titled(null);

        AssignmentReassignNaming.applyNumbers(List.of(a, b, c), List.of(), TOPIC);

        assertThat(List.of(a.getTitle(), b.getTitle(), c.getTitle()))
                .containsExactly(TOPIC + " (1)", TOPIC + " (2)", TOPIC + " (3)");
    }

    @Test
    void reassignContinuesAfterThePlainOneAndLeavesItAlone() {
        Assignment first = titled(TOPIC);
        Assignment next = titled(null);

        AssignmentReassignNaming.applyNumbers(List.of(next), List.of(first), TOPIC);

        assertThat(first.getTitle()).isEqualTo(TOPIC);
        assertThat(next.getTitle()).isEqualTo(TOPIC + " (2)");
    }

    @Test
    void reassignContinuesAfterTheHighestNumberEvenWithGaps() {
        Assignment second = titled(TOPIC + " (2)");
        Assignment fifth = titled(TOPIC + " (5)");
        Assignment a = titled(null);
        Assignment b = titled(null);

        AssignmentReassignNaming.applyNumbers(List.of(a, b), List.of(second, fifth), TOPIC);

        assertThat(a.getTitle()).isEqualTo(TOPIC + " (6)");
        assertThat(b.getTitle()).isEqualTo(TOPIC + " (7)");
    }

    @Test
    void otherNamesDoNotCount() {
        assertThat(AssignmentReassignNaming.numberOf("Ôn tập giữa kỳ", TOPIC)).isZero();
        assertThat(AssignmentReassignNaming.numberOf(TOPIC + " 2", TOPIC)).isZero();
        assertThat(AssignmentReassignNaming.numberOf(TOPIC + " (x)", TOPIC)).isZero();
        assertThat(AssignmentReassignNaming.numberOf(TOPIC, TOPIC)).isEqualTo(1);
        assertThat(AssignmentReassignNaming.numberOf(" " + TOPIC + " (12) ", TOPIC)).isEqualTo(12);
    }

    @Test
    void sameTargetIsTheWholeClassOrTheSameStudents() {
        assertThat(AssignmentReassignNaming.sameTarget(target("class", null), target(null, List.of("s1")))).isTrue();
        assertThat(AssignmentReassignNaming.sameTarget(target("group", List.of("s1", "s2")), target("group", List.of("s2", "s1")))).isTrue();
        assertThat(AssignmentReassignNaming.sameTarget(target("group", List.of("s1")), target("group", List.of("s2")))).isFalse();
        assertThat(AssignmentReassignNaming.sameTarget(target("class", null), target("students", List.of("s1")))).isFalse();
    }

    @Test
    void kindDefaultsToTrainingAndOnlyTestingIsLimitedToOneAttempt() {
        Assignment training = new Assignment();
        training.setAttemptLimit(3);
        Assignment testing = new Assignment();
        testing.setKind(Assignment.kindOf("test"));

        assertThat(training.getKind()).isEqualTo(Assignment.KIND_TRAINING);
        assertThat(training.effectiveAttemptLimit()).isNull();
        assertThat(testing.getKind()).isEqualTo(Assignment.KIND_TESTING);
        assertThat(testing.effectiveAttemptLimit()).isEqualTo(1);
        assertThat(Assignment.kindOf("practice")).isEqualTo(Assignment.KIND_TRAINING);
        assertThat(Assignment.kindOf(null)).isEqualTo(Assignment.KIND_TRAINING);
    }

    private static Assignment titled(String title) {
        Assignment assignment = new Assignment();
        assignment.setTitle(title);
        return assignment;
    }

    private static Assignment target(String mode, List<String> studentIds) {
        Assignment assignment = new Assignment();
        assignment.setRecipientMode(mode);
        assignment.setStudentIds(studentIds);
        return assignment;
    }
}
