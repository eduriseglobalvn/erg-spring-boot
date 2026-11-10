package com.erg.ergspringboot.lms.internal.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersion;
import java.util.Map;
import org.junit.jupiter.api.Test;

class QuizRunDefaultsTest {

    private QuizVersion version(Map<String, Object> runtimeQuiz) {
        QuizVersion version = new QuizVersion();
        version.setRuntimeQuiz(runtimeQuiz);
        return version;
    }

    @Test
    void anAssignmentTakesTheQuizTitleAndTimeLimit() {
        QuizVersion version = version(Map.of(
                "info", Map.of("title", " IC3 GS6 - Level 1 "),
                "settings", Map.of("enableTimeLimit", true, "timeLimit", "20:00")));
        assertThat(QuizRunDefaults.title(version)).isEqualTo("IC3 GS6 - Level 1");
        assertThat(QuizRunDefaults.timeLimitMinutes(version)).isEqualTo(20);
    }

    @Test
    void aQuizWithoutATimeLimitGivesNone() {
        assertThat(QuizRunDefaults.timeLimitMinutes(version(Map.of("settings", Map.of("enableTimeLimit", false, "timeLimit", "20:00"))))).isNull();
        assertThat(QuizRunDefaults.timeLimitMinutes(version(Map.of("settings", Map.of("timeLimit", "00:00"))))).isNull();
        assertThat(QuizRunDefaults.timeLimitMinutes(version(Map.of()))).isNull();
        assertThat(QuizRunDefaults.timeLimitMinutes(null)).isNull();
        assertThat(QuizRunDefaults.title(null)).isNull();
    }
}
