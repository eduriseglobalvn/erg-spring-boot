package com.erg.ergspringboot.lms.internal.quiz.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.lcms.quiz.publish.GradeResult;
import com.erg.ergspringboot.lcms.quiz.publish.QuestionKindDescriptor;
import com.erg.ergspringboot.lcms.quiz.publish.QuestionKindRegistry;
import com.erg.ergspringboot.lcms.quiz.publish.QuestionKindStrategy;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Golden per-kind grading tests (spec §6). Proves the server recompute matches the expected result for
 * every runtime kind so client-first and server-authoritative modes agree.
 */
class GradingEngineTest {

    private final GradingEngine engine = new GradingEngine();
    private static final BigDecimal TEN = BigDecimal.valueOf(10);

    @Test
    void singleChoiceExactMatch() {
        GradeResult right = engine.grade("single_choice", Map.of("choiceId", "b"),
                Map.of("correctChoiceId", "b"), TEN);
        assertThat(right.correct()).isTrue();
        assertThat(right.awardedPoints()).isEqualByComparingTo(TEN);

        GradeResult wrong = engine.grade("single_choice", Map.of("choiceId", "a"),
                Map.of("correctChoiceId", "b"), TEN);
        assertThat(wrong.correct()).isFalse();
        assertThat(wrong.awardedPoints()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void trueFalseUsesSameChoiceRule() {
        GradeResult result = engine.grade("true_false", Map.of("choiceId", "true"),
                Map.of("correctChoiceId", "true"), TEN);
        assertThat(result.correct()).isTrue();
    }

    @Test
    void multipleResponseAllOrNothingByDefault() {
        Map<String, Object> key = Map.of("correctChoiceIds", List.of("a", "b"));
        GradeResult partial = engine.grade("multiple_response", Map.of("choiceIds", List.of("a")), key, TEN);
        assertThat(partial.correct()).isFalse();
        assertThat(partial.awardedPoints()).isEqualByComparingTo(BigDecimal.ZERO);

        GradeResult full = engine.grade("multiple_response", Map.of("choiceIds", List.of("a", "b")), key, TEN);
        assertThat(full.correct()).isTrue();
        assertThat(full.awardedPoints()).isEqualByComparingTo(TEN);
    }

    @Test
    void multipleResponsePartialCreditWhenAccepted() {
        Map<String, Object> key = Map.of("correctChoiceIds", List.of("a", "b", "c", "d"), "acceptPartial", true);
        // 3 right, 0 wrong of 4 -> 0.75 * 10 = 7.5
        GradeResult result = engine.grade("multiple_response", Map.of("choiceIds", List.of("a", "b", "c")), key, TEN);
        assertThat(result.partiallyRight()).isTrue();
        assertThat(result.correct()).isFalse();
        assertThat(result.awardedPoints()).isEqualByComparingTo(BigDecimal.valueOf(7.5));
    }

    @Test
    void multipleResponsePenalizesWrongChoices() {
        Map<String, Object> key = Map.of("correctChoiceIds", List.of("a", "b"), "acceptPartial", true);
        // 1 right, 1 wrong of 2 correct -> (1-1)/2 = 0
        GradeResult result = engine.grade("multiple_response", Map.of("choiceIds", List.of("a", "x")), key, TEN);
        assertThat(result.awardedPoints()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void multipleResponsePartialSharesDeductExtraWrongPicksAndFloorAtZero() {
        Map<String, Object> partialKey = Map.of("correctChoiceIds", List.of("a", "b", "c", "d"), "acceptPartial", true);
        // 2 right, 1 extra wrong of 4 shares -> (2-1)/4 * 10 = 2.5
        assertThat(engine.grade("multiple_response", Map.of("choiceIds", List.of("a", "b", "x")), partialKey, TEN)
                .awardedPoints()).isEqualByComparingTo("2.5");
        // 1 right, 3 wrong -> negative ratio floored at 0
        GradeResult floored = engine.grade("multiple_response", Map.of("choiceIds", List.of("a", "x", "y", "z")),
                partialKey, TEN);
        assertThat(floored.awardedPoints()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(floored.partiallyRight()).isFalse();

        // acceptPartial off: every correct pick plus one wrong pick is not an exact set match -> 0
        Map<String, Object> strictKey = Map.of("correctChoiceIds", List.of("a", "b"), "acceptPartial", false);
        GradeResult strict = engine.grade("multiple_response", Map.of("choiceIds", List.of("a", "b", "x")), strictKey, TEN);
        assertThat(strict.correct()).isFalse();
        assertThat(strict.awardedPoints()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void shortAnswerNormalizesCaseAndSpace() {
        Map<String, Object> key = Map.of("correctAnswers", List.of("Paris", "paris "));
        GradeResult result = engine.grade("short_answer", Map.of("text", "  PARIS "), key, TEN);
        assertThat(result.correct()).isTrue();
    }

    @Test
    void shortAnswerComparesUnicodeNfcAndCollapsesInnerWhitespace() {
        // "Ha Noi" with Vietnamese diacritics typed as combining marks (NFD) must match the composed (NFC) key.
        String composed = "Hà Nội";
        String decomposed = java.text.Normalizer.normalize("Hà  Nội", java.text.Normalizer.Form.NFD);
        assertThat(decomposed).isNotEqualTo(composed);
        Map<String, Object> key = Map.of("correctAnswers", List.of(composed));
        GradeResult result = engine.grade("short_answer", Map.of("text", decomposed), key, TEN);
        assertThat(result.correct()).isTrue();
    }

    @Test
    void numericWithinTolerance() {
        Map<String, Object> key = Map.of("value", 3.14, "tolerance", 0.01);
        assertThat(engine.grade("numeric", Map.of("value", 3.15), key, TEN).correct()).isTrue();
        assertThat(engine.grade("numeric", Map.of("value", 3.2), key, TEN).correct()).isFalse();
    }

    @Test
    void sequencePerPositionRatio() {
        Map<String, Object> key = Map.of("order", List.of("1", "2", "3", "4"));
        // 2 of 4 positions right -> 5.0
        GradeResult result = engine.grade("sequence", Map.of("order", List.of("1", "2", "4", "3")), key, TEN);
        assertThat(result.awardedPoints()).isEqualByComparingTo(BigDecimal.valueOf(5.0));
        assertThat(result.partiallyRight()).isTrue();
    }

    @Test
    void matchingPairRatio() {
        Map<String, Object> key = Map.of("pairs", List.of(
                Map.of("promptId", "p1", "responseId", "r1"),
                Map.of("promptId", "p2", "responseId", "r2")
        ));
        GradeResult result = engine.grade("matching", Map.of("pairs", Map.of("p1", "r1", "p2", "r9")), key, TEN);
        assertThat(result.awardedPoints()).isEqualByComparingTo(BigDecimal.valueOf(5.0));
    }

    @Test
    void fillBlankRatio() {
        Map<String, Object> key = Map.of("blanks", List.of(
                Map.of("id", "b1", "answers", List.of("cat")),
                Map.of("id", "b2", "answers", List.of("dog"))
        ));
        GradeResult result = engine.grade("fill_blank", Map.of("blanks", Map.of("b1", "Cat", "b2", "fish")), key, TEN);
        assertThat(result.awardedPoints()).isEqualByComparingTo(BigDecimal.valueOf(5.0));
    }

    @Test
    void hotspotPointInRegion() {
        Map<String, Object> key = Map.of("regions", List.of(
                Map.of("x", 10.0, "y", 10.0, "width", 20.0, "height", 20.0)
        ));
        assertThat(engine.grade("hotspot", Map.of("x", 15.0, "y", 15.0), key, TEN).correct()).isTrue();
        assertThat(engine.grade("hotspot", Map.of("x", 100.0, "y", 5.0), key, TEN).correct()).isFalse();
    }

    @Test
    void hotspotWithSeveralAreasNeedsOnePointInEachAndNoStrayPoint() {
        Map<String, Object> key = Map.of("regions", List.of(
                Map.of("x", 0.1, "y", 0.1, "width", 0.2, "height", 0.2),
                Map.of("x", 0.6, "y", 0.6, "width", 0.2, "height", 0.2)
        ));
        Map<String, Object> first = Map.of("x", 0.15, "y", 0.15);
        Map<String, Object> second = Map.of("x", 0.7, "y", 0.7);
        Map<String, Object> stray = Map.of("x", 0.45, "y", 0.45);
        assertThat(engine.grade("hotspot", Map.of("hotspotPoints", List.of(first, second)), key, TEN).correct()).isTrue();
        assertThat(engine.grade("hotspot", Map.of("answer", Map.of("hotspotPoints", List.of(second, first))), key, TEN).correct()).isTrue();
        assertThat(engine.grade("hotspot", Map.of("hotspotPoints", List.of(first, second, stray)), key, TEN).correct()).isFalse();
        assertThat(engine.grade("hotspot", Map.of("hotspotPoints", List.of(first, first)), key, TEN).correct()).isFalse();
        assertThat(engine.grade("hotspot", Map.of("hotspotPoint", first), key, TEN).correct()).isFalse();
    }

    @Test
    void acceptsFrontendAnswerPayloadAliases() {
        assertThat(engine.grade("numeric", Map.of("numericValue", "3.15"),
                Map.of("value", 3.14, "tolerance", 0.01), TEN).correct()).isTrue();

        assertThat(engine.grade("sequence", Map.of("sequenceOrder", List.of("a", "b")),
                Map.of("order", List.of("a", "b")), TEN).correct()).isTrue();

        assertThat(engine.grade("fill_blank", Map.of("textResponses", Map.of("b1", "Cat")),
                Map.of("blanks", List.of(Map.of("id", "b1", "answers", List.of("cat")))), TEN).correct()).isTrue();

        assertThat(engine.grade("hotspot", Map.of("hotspotPoint", Map.of("x", 15, "y", 15)),
                Map.of("regions", List.of(Map.of("x", 10, "y", 10, "width", 20, "height", 20))), TEN).correct()).isTrue();
    }

    @Test
    void shortAnswerFallsBackToSingleTextBlankKey() {
        GradeResult result = engine.grade("short_answer", Map.of("textResponses", Map.of("b1", "Cat")),
                Map.of("blanks", List.of(Map.of("id", "b1", "answers", List.of("cat")))), TEN);
        assertThat(result.correct()).isTrue();
    }

    @Test
    void judgementMatrixGivesPartialCreditPerCorrectRow() {
        Map<String, Object> key = Map.of("judgements", List.of(
                Map.of("itemId", "r1", "targetId", "yes"),
                Map.of("itemId", "r2", "targetId", "no"),
                Map.of("itemId", "r3", "targetId", "yes"),
                Map.of("itemId", "r4", "targetId", "no")));

        GradeResult all = engine.grade("judgement_matrix",
                Map.of("judgementResponses", Map.of("r1", "yes", "r2", "no", "r3", "yes", "r4", "no")), key, TEN);
        assertThat(all.correct()).isTrue();
        assertThat(all.partiallyRight()).isFalse();
        assertThat(all.awardedPoints()).isEqualByComparingTo(TEN);

        GradeResult some = engine.grade("judgement_matrix",
                Map.of("judgementResponses", Map.of("r1", "yes", "r2", "yes", "r3", "yes")), key, TEN);
        assertThat(some.correct()).isFalse();
        assertThat(some.partiallyRight()).isTrue();
        assertThat(some.awardedPoints()).isEqualByComparingTo(BigDecimal.valueOf(5));

        GradeResult none = engine.grade("judgement_matrix",
                Map.of("judgementResponses", Map.of("r1", "no", "r2", "yes", "r3", "no", "r4", "yes")), key, TEN);
        assertThat(none.correct()).isFalse();
        assertThat(none.partiallyRight()).isFalse();
        assertThat(none.awardedPoints()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void judgementMatrixMalformedAnswerScoresZero() {
        Map<String, Object> key = Map.of("judgements", List.of(Map.of("itemId", "r1", "targetId", "yes")));
        for (Object answer : java.util.Arrays.asList(null, "yes", List.of("yes"), Map.of(),
                Map.of("judgementResponses", "yes"), Map.of("judgementResponses", List.of("yes")))) {
            GradeResult result = engine.grade("judgement_matrix", answer, key, TEN);
            assertThat(result.correct()).as(String.valueOf(answer)).isFalse();
            assertThat(result.awardedPoints()).as(String.valueOf(answer)).isEqualByComparingTo(BigDecimal.ZERO);
        }
        // A key without a solvable row never awards points, even to a matching null.
        Map<String, Object> unsolved = Map.of("judgements", List.of(new java.util.HashMap<>(Map.of("itemId", "r1"))));
        assertThat(engine.grade("judgement_matrix", Map.of("judgementResponses", Map.of()), unsolved, TEN)
                .awardedPoints()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void likertIsSurveyWithNoScore() {
        GradeResult result = engine.grade("likert_scale", Map.of("value", 4), Map.of(), TEN);
        assertThat(result.correct()).isNull();
        assertThat(result.awardedPoints()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(result.needsManualGrade()).isFalse();
    }

    @Test
    void essayNeedsManualGrade() {
        GradeResult result = engine.grade("essay", Map.of("text", "an answer"), Map.of(), TEN);
        assertThat(result.correct()).isNull();
        assertThat(result.needsManualGrade()).isTrue();
    }

    @Test
    void unknownKindFailsClosedInsteadOfReceivingAZeroGrade() {
        assertThatThrownBy(() -> engine.grade("future_kind", Map.of(), Map.of(), TEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unsupported question kind");
    }

    @Test
    void everyKindIsGradedByItsRegisteredStrategy() {
        Object answer = Map.of("choiceId", "a", "text", "a", "value", 1, "order", List.of("a"),
                "pairs", Map.of("a", "a"), "blanks", Map.of("a", "a"), "x", 1, "y", 1);
        Map<String, Object> key = Map.of("correctChoiceId", "a", "correctChoiceIds", List.of("a"),
                "correctAnswers", List.of("a"), "value", 1, "order", List.of("a"),
                "pairs", List.of(Map.of("promptId", "a", "responseId", "a")),
                "blanks", List.of(Map.of("id", "a", "answers", List.of("a"))),
                "regions", List.of(Map.of("x", 0, "y", 0, "width", 2, "height", 2)));
        for (QuestionKindDescriptor descriptor : QuestionKindRegistry.all()) {
            assertThat(engine.grade(descriptor.runtimeKind(), answer, key, TEN))
                    .as(descriptor.runtimeKind())
                    .isEqualTo(descriptor.strategy().grade(answer, key, TEN));
        }
        // Kinds sharing a family share one strategy, so their grading cannot drift apart.
        assertThat(QuestionKindRegistry.requireRuntimeKind("drag_drop").strategy()).isEqualTo(QuestionKindStrategy.DRAG_DROP);
        assertThat(QuestionKindRegistry.requireRuntimeKind("true_false").strategy()).isEqualTo(QuestionKindStrategy.EXACT_CHOICE);
        assertThat(engine.grade("drag_drop", answer, key, TEN).awardedPoints()).isEqualByComparingTo(TEN);
        assertThat(engine.grade("essay", answer, key, TEN).needsManualGrade()).isTrue();
    }
}
