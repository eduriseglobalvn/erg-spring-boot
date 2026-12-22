package com.erg.ergspringboot.elearning.web;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.erg.ergspringboot.common.request.quiz.MediaRequests.MediaPresignRequest;
import com.erg.ergspringboot.common.response.quiz.MediaResponses.MediaPresignResponse;
import com.erg.ergspringboot.elearning.ChatOperations;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lcms.LcmsOperations;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Chat image uploads: images only, at most 5 MB, and only the uploader commits. */
class ElearningMediaControllerTest {

    private final LcmsOperations lcms = mock(LcmsOperations.class);
    private final ChatOperations chat = mock(ChatOperations.class);
    private final ElearningMediaController controller = new ElearningMediaController(lcms, chat);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/elearning/media/presign");

    @BeforeEach
    void signIn() {
        ErgPrincipal principal = mock(ErgPrincipal.class);
        org.mockito.Mockito.when(principal.userId()).thenReturn("u");
        org.mockito.Mockito.when(principal.tenantId()).thenReturn("t");
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void presignRejectsNonImage() {
        assertThatThrownBy(() -> controller.presign(body("application/pdf", 10L), request))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> controller.presign(body(null, 10L), request))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(lcms);
    }

    @Test
    void presignRejectsOver5Mb() {
        assertThatThrownBy(() -> controller.presign(body("image/jpeg", 5_242_881L), request))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(lcms);
    }

    @Test
    void presignAcceptsJpeg() {
        org.mockito.Mockito.when(lcms.presignMedia("t", "u", body("image/jpeg", 5_242_880L)))
                .thenReturn(MediaPresignResponse.upload("m", "/put", "key"));

        controller.presign(body("image/jpeg", 5_242_880L), request);

        verify(lcms).presignMedia("t", "u", body("image/jpeg", 5_242_880L));
    }

    @Test
    void commitOfSomeoneElsesUploadNeverReachesLcms() {
        doThrow(new ResourceNotFoundException("media asset not found"))
                .when(chat).requireOwnUpload(new ChatActor("t", "u", false), "m");

        assertThatThrownBy(() -> controller.commit("m", null, request)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(lcms);
    }

    private static MediaPresignRequest body(String mimeType, Long byteSize) {
        return new MediaPresignRequest("a".repeat(64), mimeType, byteSize, "photo.jpg");
    }
}
