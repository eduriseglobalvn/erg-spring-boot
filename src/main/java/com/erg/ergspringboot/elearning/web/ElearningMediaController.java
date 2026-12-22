package com.erg.ergspringboot.elearning.web;

import com.erg.ergspringboot.common.request.quiz.MediaRequests.MediaCommitRequest;
import com.erg.ergspringboot.common.request.quiz.MediaRequests.MediaPresignRequest;
import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.common.response.quiz.MediaResponses.MediaCommitResponse;
import com.erg.ergspringboot.common.response.quiz.MediaResponses.MediaPresignResponse;
import com.erg.ergspringboot.elearning.ChatOperations;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lcms.LcmsOperations;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Image uploads for chat: the LCMS media pipeline, limited to images of at most 5 MB. */
@RestController
public class ElearningMediaController {

    private static final long MAX_IMAGE_BYTES = 5_242_880L;
    private static final String CAN_CHAT = "@methodAuthorization.isAllowedAny(authentication,"
            + " 'elearning.discussion.write_self', 'support.ticket.manage', '*')";

    private final LcmsOperations lcms;
    private final ChatOperations chat;

    public ElearningMediaController(LcmsOperations lcms, ChatOperations chat) {
        this.lcms = lcms;
        this.chat = chat;
    }

    @PostMapping("/api/v1/elearning/media/presign")
    @PreAuthorize(CAN_CHAT)
    public ApiResponse<MediaPresignResponse> presign(@RequestBody MediaPresignRequest body, HttpServletRequest request) {
        if (body.mimeType() == null || !body.mimeType().startsWith("image/")) {
            throw new BadRequestException("only images are allowed");
        }
        // The signed upload and commit both verify the real size against this declared one.
        if (body.byteSize() != null && body.byteSize() > MAX_IMAGE_BYTES) {
            throw new BadRequestException("image exceeds 5 MB");
        }
        UserAccessContext access = UserAccessContext.from(request);
        MediaPresignResponse response = lcms.presignMedia(access.tenantId(), access.userId(), body);
        if (response.deduped()) {
            chat.grantDedupedUpload(new ChatActor(access.tenantId(), access.userId(), false), response.mediaId());
        }
        return ok("Media presign resolved", response, request);
    }

    @PostMapping("/api/v1/elearning/media/{mediaId}/commit")
    @PreAuthorize(CAN_CHAT)
    public ApiResponse<MediaCommitResponse> commit(@PathVariable String mediaId,
            @RequestBody(required = false) MediaCommitRequest body, HttpServletRequest request) {
        UserAccessContext access = UserAccessContext.from(request);
        // LCMS commit is tenant-wide; without this a student could rewrite the size of anyone's asset.
        chat.requireOwnUpload(new ChatActor(access.tenantId(), access.userId(), false), mediaId);
        MediaCommitRequest resolved = new MediaCommitRequest(mediaId,
                body == null ? null : body.width(), body == null ? null : body.height());
        return ok("Media committed", lcms.commitMedia(access.tenantId(), resolved), request);
    }

    private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request) {
        return ApiResponse.success(200, message, data, request.getRequestURI(), RequestCorrelation.current(request));
    }
}
