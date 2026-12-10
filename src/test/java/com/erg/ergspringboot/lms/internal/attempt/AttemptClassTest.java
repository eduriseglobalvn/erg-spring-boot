package com.erg.ergspringboot.lms.internal.attempt;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lms.persistence.Assignment;
import org.junit.jupiter.api.Test;

/** BUG-033: an attempt counts for the class the student sits in when the homework went to a cross-class group. */
class AttemptClassTest {

    private static Assignment assignment(String classId, String mode) {
        Assignment assignment = new Assignment();
        assignment.setAcademicClassId(classId);
        assignment.setRecipientMode(mode);
        return assignment;
    }

    @Test
    void classHomeworkCountsForTheAssignmentClass() {
        assertThat(LmsAttemptUseCase.attemptClass(assignment("class-a", "class"), "class-b")).isEqualTo("class-a");
        assertThat(LmsAttemptUseCase.attemptClass(assignment("class-a", null), "class-b")).isEqualTo("class-a");
    }

    @Test
    void groupAndStudentsHomeworkCountForTheLearnersOwnClass() {
        assertThat(LmsAttemptUseCase.attemptClass(assignment("class-a", "group"), "class-b")).isEqualTo("class-b");
        assertThat(LmsAttemptUseCase.attemptClass(assignment("class-a", "students"), "class-b")).isEqualTo("class-b");
    }

    @Test
    void fallsBackWhenOneSideIsMissing() {
        assertThat(LmsAttemptUseCase.attemptClass(assignment("class-a", "group"), null)).isEqualTo("class-a");
        assertThat(LmsAttemptUseCase.attemptClass(assignment(null, "class"), "class-b")).isEqualTo("class-b");
    }
}
