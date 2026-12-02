package com.erg.ergspringboot.lms.internal.resource;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.QuizDetailResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.QuizPackageResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The teacher's kind on the assignment decides practice vs test in the learner package, not the quiz's own mode. */
class AssignmentKindPackageModeTest {

    @Test
    void testingAssignmentTurnsAPracticeQuizIntoATest() {
        QuizPackageResponse practice = pkg(Map.of("settings", Map.of("mode", "practice", "shuffle", true)));

        QuizPackageResponse result = LmsResourceQueryUseCase.withAssignmentMode(practice, "testing");

        assertThat(LmsResourceQueryUseCase.isPractice(result)).isFalse();
        assertThat(((Map<?, ?>) result.quiz().settings().get("settings")).get("shuffle")).isEqualTo(true);
    }

    @Test
    void trainingAssignmentTurnsATestQuizIntoPractice() {
        QuizPackageResponse test = pkg(Map.of("settings", Map.of("mode", "test")));

        assertThat(LmsResourceQueryUseCase.isPractice(LmsResourceQueryUseCase.withAssignmentMode(test, "training"))).isTrue();
    }

    @Test
    void missingKindKeepsThePublishedPackage() {
        QuizPackageResponse test = pkg(Map.of("settings", Map.of("mode", "test")));

        assertThat(LmsResourceQueryUseCase.withAssignmentMode(test, null)).isSameAs(test);
    }

    private static QuizPackageResponse pkg(Map<String, Object> settings) {
        return new QuizPackageResponse(1, "hash", "content", null, "auto",
                new QuizDetailResponse(null, List.of(), settings, Map.of(), Map.of()), Map.of("q1", "A"), "pkg-1");
    }
}
