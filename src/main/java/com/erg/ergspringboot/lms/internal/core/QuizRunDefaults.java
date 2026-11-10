package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersion;
import java.util.Map;

/**
 * What an assignment takes from its quiz when the teacher does not override it: the quiz already has a title and a
 * time limit (set when it was created), so assigning only schedules it.
 */
final class QuizRunDefaults {

    private QuizRunDefaults() {}

    static String title(QuizVersion version) {
        Object title = section(version, "info").get("title");
        return title instanceof String text && !text.isBlank() ? text.trim() : null;
    }

    /** Minutes of the quiz's time limit ("MM:SS" or a number), or null when it has none. */
    static Integer timeLimitMinutes(QuizVersion version) {
        Map<String, Object> settings = section(version, "settings");
        if (Boolean.FALSE.equals(settings.get("enableTimeLimit"))) return null;
        Object limit = settings.get("timeLimit");
        int minutes;
        if (limit instanceof Number number) {
            minutes = number.intValue();
        } else if (limit instanceof String text && !text.isBlank()) {
            try {
                minutes = Integer.parseInt(text.trim().split(":")[0]);
            } catch (NumberFormatException ignored) {
                return null;
            }
        } else {
            return null;
        }
        return minutes > 0 ? minutes : null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(QuizVersion version, String key) {
        if (version == null || version.getRuntimeQuiz() == null) return Map.of();
        return version.getRuntimeQuiz().get(key) instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }
}
