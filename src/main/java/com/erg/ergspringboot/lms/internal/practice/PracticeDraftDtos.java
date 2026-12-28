package com.erg.ergspringboot.lms.internal.practice;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** REST shapes of {@code /api/v1/lms/practice/drafts}, shared with the web editor and the desktop app. Times are ISO-8601 instants. */
public final class PracticeDraftDtos {

    private PracticeDraftDtos() { }

    public record CreatePracticeDraftRequest(String title, String app, String course, Integer minutes, Integer passScore) { }

    public record SavePracticeDraftRequest(Long version, String title, String course, Integer minutes, Integer passScore,
                                           List<SavePracticeDraftProject> projects) { }

    public record SavePracticeDraftProject(String id, String title, List<PracticeDraftTask> tasks) { }

    /** {@code state}: draft (something is missing), untested, failed or ready. {@code classNames}: the classes that were given this exam. */
    public record PracticeDraftSummary(String id, String examId, String title, String app, String course, int minutes, int passScore,
                                       int projectCount, int taskCount, String state, String publishedAt, boolean publishedCurrent,
                                       List<String> classNames, String ownerName, String updatedAt) { }

    /** The summary fields, then the content. {@code trial} is null when there was none since the content last changed. */
    public record PracticeDraft(String id, String examId, String title, String app, String course, int minutes, int passScore,
                                int projectCount, int taskCount, String state, String publishedAt, boolean publishedCurrent,
                                List<String> classNames, String ownerName, String updatedAt, long version, long contentVersion,
                                List<String> missing, List<PracticeDraftProject> projects, PracticeDraftTrial trial) { }

    public record PracticeDraftProject(String id, String title, PracticeDraftFile starter, PracticeDraftFile answer,
                                       List<PracticeDraftFile> extras, List<PracticeDraftTask> tasks,
                                       List<PracticeDraftSuggestion> suggestions) { }

    public record PracticeDraftFile(String id, String name, long size) { }

    public record PracticeDraftTask(String id, String skill, String text, String help, List<PracticeDraftCheck> checks) { }

    /** A rule about the result (path, op, value), or with {@code steps} one about the way of working. Also its form in exam.json. */
    public record PracticeDraftCheck(String path, @JsonInclude(JsonInclude.Include.NON_NULL) String op,
                                     @JsonInclude(JsonInclude.Include.ALWAYS) Object value, String hint,
                                     @JsonInclude(JsonInclude.Include.NON_NULL) List<PracticeDraftStep> steps,
                                     @JsonInclude(JsonInclude.Include.NON_NULL) Boolean menu,
                                     @JsonInclude(JsonInclude.Include.NON_NULL) Boolean noKeys) { }

    public record PracticeDraftStep(String id, String name) { }

    /** A difference between starter and answer that the desktop app found; {@code before} is what the starter reads. */
    public record PracticeDraftSuggestion(String path, String op, Object value, String before, String hint) { }

    public record PracticeDraftTrial(String at, String machine, String appVersion, List<PracticeTrialProject> projects) { }

    public record PracticeTrialProject(String projectId, List<PracticeTrialTask> tasks) { }

    public record PracticeTrialTask(String taskId, boolean answerPasses, boolean starterPasses, String hint) { }

    public record PracticeTrialRequest(Long contentVersion, String machine, String appVersion, List<PracticeTrialProjectResult> projects) { }

    public record PracticeTrialProjectResult(String projectId, List<PracticeTrialTask> tasks, List<PracticeDraftSuggestion> suggestions) { }
}
