package com.erg.ergspringboot.lms.internal.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lms.persistence.Assignment;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Re-assigning a package to the same class makes a separate, numbered assignment (owner rule 02/12/2026). */
class AssignmentReassignNamingTest {

    @Test
    void secondAssignRenamesTheFirstToOneAndNamesItselfTwo() {
        Assignment first = titled("Bài tập 9A9");
        Assignment next = titled("Bài tập 9A9");

        AssignmentReassignNaming.applyNumbers(next, List.of(first), next.getTitle());

        assertThat(first.getTitle()).isEqualTo("Bài tập 9A9 1");
        assertThat(next.getTitle()).isEqualTo("Bài tập 9A9 2");
    }

    @Test
    void thirdAssignLeavesEarlierTitlesAndTakesThree() {
        Assignment first = titled("Bài tập 9A9 1");
        Assignment second = titled("Bài tập 9A9 2");
        Assignment next = titled("Bài tập 9A9");

        AssignmentReassignNaming.applyNumbers(next, List.of(first, second), next.getTitle());

        assertThat(first.getTitle()).isEqualTo("Bài tập 9A9 1");
        assertThat(second.getTitle()).isEqualTo("Bài tập 9A9 2");
        assertThat(next.getTitle()).isEqualTo("Bài tập 9A9 3");
    }

    @Test
    void titleThatEndsInOneIsStillNumbered() {
        Assignment first = titled("Unit 1");
        Assignment next = titled("Unit 1");

        AssignmentReassignNaming.applyNumbers(next, List.of(first), next.getTitle());

        assertThat(first.getTitle()).isEqualTo("Unit 1 1");
        assertThat(next.getTitle()).isEqualTo("Unit 1 2");
    }

    @Test
    void aFirstAssignmentTheTeacherRenamedKeepsItsName() {
        Assignment first = titled("Ôn tập giữa kỳ");
        Assignment next = titled("Bài tập 9A9");

        AssignmentReassignNaming.applyNumbers(next, List.of(first), next.getTitle());

        assertThat(first.getTitle()).isEqualTo("Ôn tập giữa kỳ");
        assertThat(next.getTitle()).isEqualTo("Bài tập 9A9 2");
    }

    @Test
    void aNumberLeftByAnArchivedAssignmentIsNotReused() {
        Assignment second = titled("Bài tập 9A9 2");
        Assignment next = titled("Bài tập 9A9");

        AssignmentReassignNaming.applyNumbers(next, List.of(second), next.getTitle());

        assertThat(second.getTitle()).isEqualTo("Bài tập 9A9 2");
        assertThat(next.getTitle()).isEqualTo("Bài tập 9A9 3");
    }

    @Test
    void firstEverAssignKeepsItsTitle() {
        Assignment next = titled("Bài tập 9A9");

        AssignmentReassignNaming.applyNumbers(next, List.of(), next.getTitle());

        assertThat(next.getTitle()).isEqualTo("Bài tập 9A9");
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
}
