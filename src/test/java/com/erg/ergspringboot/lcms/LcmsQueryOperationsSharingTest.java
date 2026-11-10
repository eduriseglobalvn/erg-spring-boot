package com.erg.ergspringboot.lcms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.QuestionBankQuizOptionResponse;
import com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.QuestionBankWorkspaceResponse;
import com.erg.ergspringboot.lcms.quiz.sharing.QuizSharingService;
import java.util.List;
import org.junit.jupiter.api.Test;

class LcmsQueryOperationsSharingTest {

    private static QuestionBankQuizOptionResponse quiz(String id, String owner, String sharing) {
        return new QuestionBankQuizOptionResponse(id, id, "published", "train", null, null, null, List.of(), 0, null,
                null, null, owner, null, owner, sharing, null, false);
    }

    @Test
    void aTeacherSeesSharedQuizzesAndTheirOwnMarkedAsTheirs() {
        LcmsReadPort reads = mock(LcmsReadPort.class);
        QuizSharingService sharing = mock(QuizSharingService.class);
        when(sharing.isCurator()).thenReturn(false);
        when(reads.questionBankWorkspace("t", null, null, null, null, null, null, false, 0, 20))
                .thenReturn(new QuestionBankWorkspaceResponse("t", null, List.of(), List.of(), List.of(), List.of(
                        quiz("shared", "admin", "SHARED"),
                        quiz("mine", "teacher-a", "PRIVATE"),
                        quiz("theirs", "teacher-b", "PRIVATE"),
                        quiz("proposed", "teacher-b", "PENDING"))));

        List<QuestionBankQuizOptionResponse> seen = new LcmsQueryOperations(reads, sharing)
                .questionBankWorkspaceFor("teacher-a", "t", null, null, null, null, null, null, false, 0, 20)
                .quizzes();

        assertThat(seen).extracting(QuestionBankQuizOptionResponse::id).containsExactly("shared", "mine");
        assertThat(seen).extracting(QuestionBankQuizOptionResponse::ownedByMe).containsExactly(false, true);
    }
}
