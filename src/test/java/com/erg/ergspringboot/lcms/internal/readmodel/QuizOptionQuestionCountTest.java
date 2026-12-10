package com.erg.ergspringboot.lcms.internal.readmodel;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuizOptionProjection;
import java.util.List;
import org.junit.jupiter.api.Test;

class QuizOptionQuestionCountTest {

    @Test
    void editorQuizCountsTheQuestionsOfItsPublishedVersion() {
        // Editor-authored quizzes link no bank rows, so questionIds is empty; the published version has the questions.
        var option = new QuestionBankQuizOptionProjection(
                "quiz-1", "Cộng tác", "published", "train", "s", "l", "c", List.of(), null, null, 3L);

        assertThat(LcmsWorkspaceResponseMapper.toQuizOption(option, null).questionCount()).isEqualTo(3);
    }

    @Test
    void bankQuizKeepsItsLinkedQuestionCount() {
        var option = new QuestionBankQuizOptionProjection(
                "quiz-2", "Từ ngân hàng", "draft", "train", "s", "l", "c", List.of("q1", "q2"), null, null, 0L);

        assertThat(LcmsWorkspaceResponseMapper.toQuizOption(option, null).questionCount()).isEqualTo(2);
    }

    @Test
    void aTeachersQuizIsLabelledForTheTeacherTabNotTheSystemBank() {
        // The admin bank lists only quizzes not labelled «Giáo viên» under "Toàn ERG"; the teacher bank shows them as "Của tôi".
        var teacher = new QuestionBankQuizOptionProjection("quiz-3", "Của GV", "published", "train", "s", "l", "c",
                List.of(), "teacher-1", null, 0L, "teacher", "GV 1", null);
        var system = new QuestionBankQuizOptionProjection("quiz-4", "Hệ thống", "published", "train", "s", "l", "c",
                List.of(), "pdt-1", null, 0L, "lcms", "PĐT", null);

        assertThat(LcmsWorkspaceResponseMapper.toQuizOption(teacher, null).scopeLabel()).isEqualTo("Giáo viên");
        assertThat(LcmsWorkspaceResponseMapper.toQuizOption(system, null).scopeLabel()).isNotEqualTo("Giáo viên");
    }

    @Test
    void anOffCurriculumPackageCarriesItsMarkerAndGroup() {
        var offKct = new QuestionBankQuizOptionProjection("quiz-5", "IC3 Đề 1", "published", "test", null, null, null,
                List.of(), "pdt-1", null, 30L, "lcms", "PĐT", null, true, "IC3");
        var kct = new QuestionBankQuizOptionProjection("quiz-6", "KCT", "published", "train", "s", "l", "c",
                List.of(), "pdt-1", null, 0L, "lcms", "PĐT", null);

        var option = LcmsWorkspaceResponseMapper.toQuizOption(offKct, null);
        assertThat(option.offCurriculum()).isTrue();
        assertThat(option.collectionLabel()).isEqualTo("IC3");
        assertThat(LcmsWorkspaceResponseMapper.toQuizOption(kct, null).offCurriculum()).isFalse();
    }
}
