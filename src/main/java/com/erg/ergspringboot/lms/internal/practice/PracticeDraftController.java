package com.erg.ergspringboot.lms.internal.practice;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.lms.authorization.LmsAssignmentCreate;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.CreatePracticeDraftRequest;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraft;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftSummary;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeTrialRequest;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.SavePracticeDraftRequest;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Writing exams for the desktop app on the web. The service limits every call to the teacher's own drafts. */
@RestController
@RequestMapping("/api/v1/lms/practice/drafts")
public class PracticeDraftController {

    static final String CONTENT_VERSION = "X-Content-Version";

    private final PracticeDraftService drafts;

    public PracticeDraftController(PracticeDraftService drafts) {
        this.drafts = drafts;
    }

    @GetMapping
    @LmsAssignmentCreate
    public ApiResponse<List<PracticeDraftSummary>> listPracticeDrafts(HttpServletRequest request) {
        return ok("Practice drafts", drafts.list(UserAccessContext.from(request)), request);
    }

    @PostMapping
    @LmsAssignmentCreate
    public ApiResponse<PracticeDraft> createPracticeDraft(@RequestBody CreatePracticeDraftRequest body, HttpServletRequest request) {
        return ok("Practice draft created", drafts.create(UserAccessContext.from(request), body), request);
    }

    @GetMapping("/{id}")
    @LmsAssignmentCreate
    public ApiResponse<PracticeDraft> getPracticeDraft(@PathVariable String id, HttpServletRequest request) {
        return ok("Practice draft", drafts.get(UserAccessContext.from(request), id), request);
    }

    @PutMapping("/{id}")
    @LmsAssignmentCreate
    public ApiResponse<PracticeDraft> savePracticeDraft(@PathVariable String id, @RequestBody SavePracticeDraftRequest body,
                                                        HttpServletRequest request) {
        return ok("Practice draft saved", drafts.save(UserAccessContext.from(request), id, body), request);
    }

    @DeleteMapping("/{id}")
    @LmsAssignmentCreate
    public ApiResponse<Void> deletePracticeDraft(@PathVariable String id, HttpServletRequest request) {
        drafts.delete(UserAccessContext.from(request), id);
        return ok("Practice draft deleted", null, request);
    }

    @PutMapping(value = "/{id}/projects/{projectId}/files/{kind}", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @LmsAssignmentCreate
    public ApiResponse<PracticeDraft> putPracticeDraftFile(@PathVariable String id, @PathVariable String projectId, @PathVariable String kind,
                                                           @RequestParam String name, @RequestBody byte[] body, HttpServletRequest request) {
        return ok("Practice draft file stored", drafts.putFile(UserAccessContext.from(request), id, projectId, kind, name, body), request);
    }

    @DeleteMapping("/{id}/files/{fileId}")
    @LmsAssignmentCreate
    public ApiResponse<PracticeDraft> deletePracticeDraftFile(@PathVariable String id, @PathVariable String fileId, HttpServletRequest request) {
        return ok("Practice draft file deleted", drafts.deleteFile(UserAccessContext.from(request), id, fileId), request);
    }

    @GetMapping("/{id}/files/{fileId}")
    @LmsAssignmentCreate
    public ResponseEntity<byte[]> practiceDraftFile(@PathVariable String id, @PathVariable String fileId, HttpServletRequest request) {
        return bytes().body(drafts.file(UserAccessContext.from(request), id, fileId));
    }

    @GetMapping("/{id}/package")
    @LmsAssignmentCreate
    public ResponseEntity<byte[]> practiceDraftPackage(@PathVariable String id, HttpServletRequest request) {
        PracticeDraftService.DraftPackage built = drafts.authorPackage(UserAccessContext.from(request), id);
        return bytes().header(CONTENT_VERSION, Long.toString(built.contentVersion())).body(built.body());
    }

    @PostMapping("/{id}/trial")
    @LmsAssignmentCreate
    public ApiResponse<PracticeDraft> storePracticeDraftTrial(@PathVariable String id, @RequestBody PracticeTrialRequest body,
                                                              HttpServletRequest request) {
        return ok("Practice draft trial stored", drafts.trial(UserAccessContext.from(request), id, body), request);
    }

    @PostMapping("/{id}/publish")
    @LmsAssignmentCreate
    public ApiResponse<PracticeDraft> publishPracticeDraft(@PathVariable String id, HttpServletRequest request) {
        return ok("Practice draft published", drafts.publish(UserAccessContext.from(request), id), request);
    }

    private static ResponseEntity.BodyBuilder bytes() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header("X-Content-Type-Options", "nosniff");
    }

    private static <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request) {
        return ApiResponse.success(200, message, data, request.getRequestURI(), RequestCorrelation.current(request));
    }
}
