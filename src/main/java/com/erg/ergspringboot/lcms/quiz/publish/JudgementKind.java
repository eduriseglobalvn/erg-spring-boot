package com.erg.ergspringboot.lcms.quiz.publish;

import static com.erg.ergspringboot.lcms.quiz.publish.AnswerGrading.*;
import static com.erg.ergspringboot.lcms.quiz.publish.AnswerKeySources.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** judgement_matrix phases for {@link QuestionKindStrategy#JUDGEMENT}: every statement row has one correct column. */
final class JudgementKind {

    private JudgementKind() {
    }

    static void stripAnswers(Map<String, Object> body) {
        stripListItems(body, "judgementRows", "correctColumnId");
        body.remove("judgements");
    }

    static void extractAnswerKey(Map<String, Object> slide, Map<String, Object> key) {
        List<Map<String, Object>> columns = mapList(slide.get("judgementColumns"));
        List<Map<String, Object>> rows = mapList(slide.get("judgementRows"));
        if (columns.size() < 2 || rows.isEmpty()) {
            return;
        }
        Set<String> columnIds = new LinkedHashSet<>();
        columns.forEach(column -> columnIds.add(string(column.get("id"))));
        List<Map<String, Object>> judgements = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String target = string(row.get("correctColumnId"));
            Map<String, Object> judgement = new LinkedHashMap<>();
            judgement.put("itemId", string(row.get("id")));
            judgement.put("targetId", target != null && columnIds.contains(target) ? target : null);
            judgements.add(judgement);
        }
        key.put("judgements", judgements);
    }

    static String missingAnswerKey(Map<String, Object> key) {
        List<Map<String, Object>> judgements = mapList(key.get("judgements"));
        boolean incomplete = judgements.isEmpty()
                || judgements.stream().anyMatch(row -> blank(row.get("itemId")) || blank(row.get("targetId")));
        return incomplete ? "correct column for every statement" : null;
    }

    /** Per-row ratio: each statement answered with its correct column earns an equal share. */
    static GradeResult grade(Object rawAnswer, Map<String, Object> key, BigDecimal max) {
        List<Map<String, Object>> expected = mapList(key.get("judgements"));
        Map<String, Object> actual = answerMap(answerValue(rawAnswer, "judgementResponses"));
        if (expected.isEmpty()) {
            return zero();
        }
        long right = expected.stream()
                .filter(row -> row.get("targetId") != null
                        && string(row.get("targetId")).equals(string(actual.get(string(row.get("itemId"))))))
                .count();
        return ratioResult(right, expected.size(), max);
    }
}
