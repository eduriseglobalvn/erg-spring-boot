package com.erg.ergspringboot.controller.curriculum;

import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.curriculum.authorization.CurriculumManage;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumHardDeleteResponse;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumImpactResponse;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumLevelResponse;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumNodeRequest;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumSubjectResponse;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumTopicResponse;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumTreeResponse;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumTeachingPlanRequest;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumTeachingPlanResponse;
import com.erg.ergspringboot.curriculum.CurriculumTeachingPlanService;
import com.erg.ergspringboot.curriculum.CurriculumClassSubjectService;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumClassSubjectsRequest;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumClassSubjectsResponse;
import com.erg.ergspringboot.curriculum.CurriculumProgramService;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumProgramRequest;
import com.erg.ergspringboot.curriculum.CurriculumDtos.CurriculumProgramResponse;
import com.erg.ergspringboot.curriculum.CurriculumOperations;
import com.erg.ergspringboot.authorization.AuthorizationOperations;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/curriculum")
public class CurriculumController {

    private final CurriculumOperations curriculumService;
    private final CurriculumTeachingPlanService teachingPlanService;
    private final AuthorizationOperations authorization;
    private final CurriculumProgramService programService;
    private final CurriculumClassSubjectService classSubjectService;

    public CurriculumController(CurriculumOperations curriculumService, CurriculumTeachingPlanService teachingPlanService,
                                AuthorizationOperations authorization, CurriculumProgramService programService,
                                CurriculumClassSubjectService classSubjectService) {
        this.curriculumService = curriculumService;
        this.teachingPlanService = teachingPlanService;
        this.authorization = authorization;
        this.programService = programService;
        this.classSubjectService = classSubjectService;
    }

    @GetMapping("/program")
    public ApiResponse<CurriculumProgramResponse> program(
            @RequestParam String subjectId, @RequestParam String levelId, @RequestParam String academicYear,
            HttpServletRequest request) {
        return ok("Curriculum program loaded", programService.get(subjectId, levelId, canonicalYear(academicYear),access(request)), request);
    }

    @org.springframework.web.bind.annotation.PutMapping("/program")
    public ApiResponse<CurriculumProgramResponse> upsertProgram(
            @RequestParam String subjectId, @RequestParam String levelId, @RequestParam String academicYear,
            @RequestBody CurriculumProgramRequest body, HttpServletRequest request) {
        return ok("Curriculum program saved", programService.upsert(subjectId, levelId, canonicalYear(academicYear),body, access(request)), request);
    }

    @GetMapping("/teaching-plan")
    public ApiResponse<CurriculumTeachingPlanResponse> teachingPlan(
            @RequestParam String schoolId, @RequestParam String subjectId, @RequestParam String academicYear,
            HttpServletRequest request) {
        return ok("Curriculum teaching plan loaded",
                teachingPlanService.get(schoolId, subjectId, canonicalYear(academicYear),access(request), hasGlobalCurriculumPermission()), request);
    }

    @org.springframework.web.bind.annotation.PutMapping("/teaching-plan")
    public ApiResponse<CurriculumTeachingPlanResponse> upsertTeachingPlan(
            @RequestParam String schoolId, @RequestParam String subjectId, @RequestParam String academicYear,
            @RequestBody CurriculumTeachingPlanRequest body, HttpServletRequest request) {
        return ok("Curriculum teaching plan saved",
                teachingPlanService.upsert(schoolId, subjectId, canonicalYear(academicYear),body, access(request), hasGlobalCurriculumPermission()), request);
    }

    @GetMapping("/class-subjects")
    public ApiResponse<CurriculumClassSubjectsResponse> classSubjects(
            @RequestParam String schoolId, @RequestParam(required = false) String academicYear, HttpServletRequest request) {
        return ok("Curriculum class subjects loaded",
                classSubjectService.get(schoolId, canonicalYear(academicYear),access(request), hasGlobalCurriculumPermission()), request);
    }

    @org.springframework.web.bind.annotation.PutMapping("/class-subjects")
    public ApiResponse<CurriculumClassSubjectsResponse> replaceClassSubjects(
            @RequestParam String schoolId, @RequestParam String academicYear,
            @RequestBody CurriculumClassSubjectsRequest body, HttpServletRequest request) {
        return ok("Curriculum class subjects saved",
                classSubjectService.replace(schoolId, canonicalYear(academicYear),body, access(request), hasGlobalCurriculumPermission()), request);
    }

    /**
     * "2026–2027" (the school year's display name, with an en dash) and "2026 - 2027" are stored as "2026-2027":
     * the class log looks rows up by the hyphen form, so any other spelling is never found.
     */
    static String canonicalYear(String academicYear) {
        return academicYear == null ? null : academicYear.replaceAll("\\s*[\\u2010-\\u2015\\u2212]\\s*|\\s*-\\s*", "-").trim();
    }

    private boolean hasGlobalCurriculumPermission() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof ErgPrincipal principal)) return false;
        return authorization.isAllowed(principal, "curriculum.manage", null, principal.tenantId())
                || authorization.isAllowed(principal, "*", null, principal.tenantId());
    }

    @GetMapping("/tree")
    public ApiResponse<CurriculumTreeResponse> tree(
            @RequestParam(required = false) String status,
            HttpServletRequest request
    ) {
        curriculumService.requireReadableTreeStatus(status);
        return ok("Curriculum tree loaded", curriculumService.listTree(status, access(request)), request);
    }

    @PostMapping("/subjects")
    public ApiResponse<CurriculumSubjectResponse> createSubject(
            @RequestBody CurriculumNodeRequest body,
            HttpServletRequest request
    ) {
        return ok("Curriculum subject created", curriculumService.createSubject(body, access(request)), request);
    }

    @PatchMapping("/subjects/{id}")
    public ApiResponse<CurriculumSubjectResponse> updateSubject(
            @PathVariable String id,
            @RequestBody CurriculumNodeRequest body,
            HttpServletRequest request
    ) {
        return ok("Curriculum subject updated", curriculumService.updateSubject(id, body, access(request)), request);
    }

    @PostMapping("/subjects/{id}/archive")
    public ApiResponse<CurriculumSubjectResponse> archiveSubject(
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return ok("Curriculum subject archived", curriculumService.archiveSubject(id, access(request)), request);
    }

    @DeleteMapping("/subjects/{id}")
    public ApiResponse<CurriculumHardDeleteResponse> hardDeleteSubject(
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return ok("Curriculum subject hard deleted", curriculumService.hardDeleteSubject(id, access(request)), request);
    }

    @CurriculumManage
    @GetMapping("/subjects/{id}/impact")
    public ApiResponse<CurriculumImpactResponse> subjectImpact(
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return ok("Curriculum subject impact loaded", curriculumService.subjectImpact(id, access(request)), request);
    }

    @PostMapping("/subjects/{subjectId}/levels")
    public ApiResponse<CurriculumLevelResponse> createLevel(
            @PathVariable String subjectId,
            @RequestBody CurriculumNodeRequest body,
            HttpServletRequest request
    ) {
        return ok("Curriculum level created", curriculumService.createLevel(subjectId, body, access(request)), request);
    }

    @PatchMapping("/levels/{id}")
    public ApiResponse<CurriculumLevelResponse> updateLevel(
            @PathVariable String id,
            @RequestBody CurriculumNodeRequest body,
            HttpServletRequest request
    ) {
        return ok("Curriculum level updated", curriculumService.updateLevel(id, body, access(request)), request);
    }

    @PostMapping("/levels/{id}/archive")
    public ApiResponse<CurriculumLevelResponse> archiveLevel(
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return ok("Curriculum level archived", curriculumService.archiveLevel(id, access(request)), request);
    }

    @DeleteMapping("/levels/{id}")
    public ApiResponse<CurriculumHardDeleteResponse> hardDeleteLevel(
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return ok("Curriculum level hard deleted", curriculumService.hardDeleteLevel(id, access(request)), request);
    }

    @CurriculumManage
    @GetMapping("/levels/{id}/impact")
    public ApiResponse<CurriculumImpactResponse> levelImpact(
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return ok("Curriculum level impact loaded", curriculumService.levelImpact(id, access(request)), request);
    }

    @PostMapping("/levels/{levelId}/topics")
    public ApiResponse<CurriculumTopicResponse> createTopic(
            @PathVariable String levelId,
            @RequestBody CurriculumNodeRequest body,
            HttpServletRequest request
    ) {
        return ok("Curriculum topic created", curriculumService.createTopic(levelId, body, access(request)), request);
    }

    @PatchMapping("/topics/{id}")
    public ApiResponse<CurriculumTopicResponse> updateTopic(
            @PathVariable String id,
            @RequestBody CurriculumNodeRequest body,
            HttpServletRequest request
    ) {
        return ok("Curriculum topic updated", curriculumService.updateTopic(id, body, access(request)), request);
    }

    @PostMapping("/topics/{id}/archive")
    public ApiResponse<CurriculumTopicResponse> archiveTopic(
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return ok("Curriculum topic archived", curriculumService.archiveTopic(id, access(request)), request);
    }

    @DeleteMapping("/topics/{id}")
    public ApiResponse<CurriculumHardDeleteResponse> hardDeleteTopic(
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return ok("Curriculum topic hard deleted", curriculumService.hardDeleteTopic(id, access(request)), request);
    }

    @CurriculumManage
    @GetMapping("/topics/{id}/impact")
    public ApiResponse<CurriculumImpactResponse> topicImpact(
            @PathVariable String id,
            HttpServletRequest request
    ) {
        return ok("Curriculum topic impact loaded", curriculumService.topicImpact(id, access(request)), request);
    }

    private UserAccessContext access(HttpServletRequest request) {
        return UserAccessContext.from(request);
    }

    private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request) {
        return ApiResponse.success(200, message, data, request.getRequestURI(), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return com.erg.ergspringboot.platform.web.RequestCorrelation.current(request);
    }
}
