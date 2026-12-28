package com.erg.ergspringboot.lms.internal.practice;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftCheck;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftFile;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftProject;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftStep;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftSuggestion;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftTask;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftTrial;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeTrialProject;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeTrialProjectResult;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeTrialTask;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.SavePracticeDraftProject;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** The pure part of exam drafts: what a teacher may send, and what a draft still lacks. Messages are shown to the teacher as they are. */
final class PracticeDraftRules {

    static final int MAX_FILE = 20 << 20;
    private static final int MAX_PROJECTS = 40;
    private static final int MAX_TASKS_PER_PROJECT = 40;
    private static final int MAX_CHECKS = 12;
    private static final int MAX_STEPS = 20;
    private static final int MAX_SUGGESTIONS = 300;
    private static final int MAX_EXTRAS = 30;
    /** The desktop app refuses a package with more than 1000 entries. */
    private static final int MAX_FILES = 900;
    private static final int LONG_TEXT = 4000;
    private static final int SHORT_TEXT = 1000;

    static final Map<String, String> EXTENSIONS = Map.of("word", ".docx", "excel", ".xlsx", "powerpoint", ".pptx");
    /** The main part of each document type, as its zip directory names it (Office also writes document2.xml). */
    private static final Map<String, String> MAIN_PARTS = Map.of("word", "word/document", "excel", "xl/workbook",
            "powerpoint", "ppt/presentation");
    /** Same list as MosLibrary.ExtraTypes of the desktop app. */
    private static final Set<String> EXTRA_TYPES = Set.of(".png", ".jpg", ".jpeg", ".gif", ".bmp", ".svg", ".docx", ".dotx", ".xlsx", ".xltx",
            ".pptx", ".potx", ".thmx", ".txt", ".csv", ".rtf", ".pdf", ".mp3", ".wav", ".mp4", ".wmv", ".glb", ".obj", ".fbx", ".3mf",
            ".stl", ".ply");
    private static final Set<String> ZIP_TYPES = Set.of(".docx", ".dotx", ".xlsx", ".xltx", ".pptx", ".potx", ".thmx", ".3mf");
    private static final Set<String> OPS = Set.of("ne", "contains", "lacks", "gte", "lte");
    /** 64: a hand-in keeps that much of a task id, and "-dap-an" still fits the app's 100. */
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");
    static final Pattern DEVICE_NAME = Pattern.compile("^(con|prn|aux|nul|com\\d|lpt\\d)\\s*(\\.|$)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern BAD_FILE_CHARACTER = Pattern.compile("[\\x00-\\x1f\"<>|:*?\\\\/]");

    private PracticeDraftRules() { }

    // ---------- what the teacher sends ----------

    static String required(String value, String label, int max) {
        String text = text(value, label, max).trim();
        if (text.isEmpty()) throw new BadRequestException("Chưa nhập " + label + ".");
        return text;
    }

    /** May be empty: a draft is saved half-written. */
    static String text(String value, String label, int max) {
        if (value == null) return "";
        if (value.length() > max) throw new BadRequestException("Phần " + label + " dài quá " + max + " ký tự.");
        if (value.indexOf('\0') >= 0) throw new BadRequestException("Phần " + label + " có ký tự không dùng được.");
        return value;
    }

    static int number(Integer value, int min, int max, String label) {
        if (value == null || value < min || value > max) throw new BadRequestException("Phần " + label + " phải từ " + min + " đến " + max + ".");
        return value;
    }

    /** The sent projects, with the files and suggestions the stored ones of the same id have. */
    static List<PracticeDraftProject> merge(List<PracticeDraftProject> stored, List<SavePracticeDraftProject> sent) {
        Set<String> ids = new HashSet<>();
        List<PracticeDraftProject> merged = list(sent, MAX_PROJECTS, "Một đề có tối đa " + MAX_PROJECTS + " project.").stream().map(p -> {
            requireId(p.id(), ids, "project");
            if (DEVICE_NAME.matcher(p.id()).find()) throw new BadRequestException("Mã project không dùng được.");
            String title = text(p.title(), "tên project", 240);
            Set<String> taskIds = new HashSet<>();
            List<PracticeDraftTask> tasks = list(p.tasks(), MAX_TASKS_PER_PROJECT, "Một project có tối đa " + MAX_TASKS_PER_PROJECT + " nhiệm vụ.")
                    .stream().map(t -> task(t, taskIds)).toList();
            return stored.stream().filter(s -> s.id().equals(p.id())).findFirst()
                    .map(s -> new PracticeDraftProject(s.id(), title, s.starter(), s.answer(), s.extras(), tasks, s.suggestions()))
                    .orElseGet(() -> new PracticeDraftProject(p.id(), title, null, null, List.of(), tasks, List.of()));
        }).toList();
        if (taskCount(merged) > PracticeAttemptService.MAX_TASKS) {
            throw new BadRequestException("Một đề có tối đa " + PracticeAttemptService.MAX_TASKS + " nhiệm vụ.");
        }
        return merged;
    }

    private static PracticeDraftTask task(PracticeDraftTask t, Set<String> ids) {
        requireId(t.id(), ids, "nhiệm vụ");
        return new PracticeDraftTask(t.id(), text(t.skill(), "kỹ năng", 200), text(t.text(), "đề bài", LONG_TEXT), text(t.help(), "hướng dẫn", LONG_TEXT),
                list(t.checks(), MAX_CHECKS, "Một nhiệm vụ có tối đa " + MAX_CHECKS + " điều kiện chấm.").stream()
                        .map(PracticeDraftRules::check).toList());
    }

    private static PracticeDraftCheck check(PracticeDraftCheck c) {
        String hint = text(c.hint(), "gợi ý khi sai", SHORT_TEXT);
        if (c.steps() == null) return new PracticeDraftCheck(path(c.path()), op(c.op()), value(c.value()), hint, null, null, null);
        List<PracticeDraftStep> steps = list(c.steps(), MAX_STEPS, "Một điều kiện về cách làm có tối đa " + MAX_STEPS + " bước.").stream()
                .map(s -> new PracticeDraftStep(required(s.id(), "mã nút của bước", 200), text(s.name(), "tên bước", 200))).toList();
        return new PracticeDraftCheck("", null, null, hint, steps, flag(c.menu()), flag(c.noKeys()));
    }

    private static Boolean flag(Boolean value) {
        return Boolean.TRUE.equals(value) ? true : null;
    }

    private static String path(String value) {
        return text(value, "vị trí cần chấm", 500).trim();
    }

    private static String op(String value) {
        if (value != null && !OPS.contains(value)) throw new BadRequestException("Cách so sánh của điều kiện chấm không hợp lệ.");
        return value;
    }

    private static Object value(Object value) {
        if (value instanceof String s) return text(s, "giá trị cần chấm", LONG_TEXT);
        if (value == null || value instanceof Boolean || value instanceof Number n && Double.isFinite(n.doubleValue())) return value;
        throw new BadRequestException("Giá trị cần chấm phải là chữ, số hoặc có/không.");
    }

    private static void requireId(String id, Set<String> seen, String label) {
        if (id == null || !ID.matcher(id).matches()) throw new BadRequestException("Mã " + label + " không hợp lệ.");
        if (!seen.add(id.toLowerCase(Locale.ROOT))) throw new BadRequestException("Mã " + label + " bị trùng: " + id + ".");
    }

    private static <T> List<T> list(List<T> values, int max, String tooMany) {
        if (values == null) return List.of();
        if (values.size() > max) throw new BadRequestException(tooMany);
        if (values.stream().anyMatch(Objects::isNull)) throw new BadRequestException("Dữ liệu gửi lên bị thiếu.");
        return values;
    }

    // ---------- files ----------

    /** The cleaned file name, once the name, the type and the bytes are fine for {@code kind}. */
    static String requireFile(String app, String kind, String name, byte[] body) {
        boolean extra = "extra".equals(kind);
        if (!extra && !"starter".equals(kind) && !"answer".equals(kind)) throw new BadRequestException("Loại file không hợp lệ.");
        String clean = name == null ? "" : Normalizer.normalize(name, Normalizer.Form.NFC);
        String type = clean.substring(Math.max(clean.lastIndexOf('.'), 0)).toLowerCase(Locale.ROOT);
        if (extra ? !EXTRA_TYPES.contains(type) : !EXTENSIONS.get(app).equals(type)) {
            throw new BadRequestException(extra
                    ? "File bổ trợ phải là ảnh, âm thanh, video, mô hình 3D, văn bản, PDF hoặc file Office không có macro."
                    : "Chọn một file " + EXTENSIONS.get(app) + ".");
        }
        if (clean.length() > 120 || clean.startsWith(".") || clean.startsWith("~") || BAD_FILE_CHARACTER.matcher(clean).find()
                || DEVICE_NAME.matcher(clean).find()) {
            throw new BadRequestException("Tên file không dùng được. Đổi tên ngắn gọn, không có ký tự đặc biệt rồi tải lên lại.");
        }
        if (body == null || body.length == 0) throw new BadRequestException("File trống.");
        if (body.length > MAX_FILE) throw new BadRequestException("File lớn hơn " + (MAX_FILE >> 20) + " MB.");
        if (!extra && !(isZip(body) && contains(body, MAIN_PARTS.get(app))) || extra && ZIP_TYPES.contains(type) && !isZip(body)) {
            throw new BadRequestException("File bị hỏng, có mật khẩu hoặc không đúng loại. Mở bằng Office, lưu lại rồi tải lên lại.");
        }
        return clean;
    }

    /** Starts like a zip and has the end record, so it is not cut off. */
    private static boolean isZip(byte[] body) {
        return body.length > 22 && body[0] == 'P' && body[1] == 'K' && body[2] == 3 && body[3] == 4 && contains(body, "PK\5\6");
    }

    private static boolean contains(byte[] body, String ascii) {
        return new String(body, StandardCharsets.ISO_8859_1).contains(ascii);
    }

    /** The projects with one more file. It replaces the starter, the answer, or the support file of the same name. */
    static List<PracticeDraftProject> place(List<PracticeDraftProject> projects, String projectId, String kind, PracticeDraftFile file) {
        if (projects.stream().noneMatch(p -> p.id().equals(projectId))) {
            throw new ResourceNotFoundException("Không tìm thấy project này trong đề. Lưu đề rồi tải file lên lại.");
        }
        List<PracticeDraftProject> placed = projects.stream().map(p -> !p.id().equals(projectId) ? p : switch (kind) {
            case "starter" -> files(p, file, p.answer(), p.extras());
            case "answer" -> files(p, p.starter(), file, p.extras());
            default -> files(p, p.starter(), p.answer(),
                    Stream.concat(p.extras().stream().filter(x -> !x.name().equalsIgnoreCase(file.name())), Stream.of(file)).toList());
        }).toList();
        if (placed.stream().anyMatch(p -> p.extras().size() > MAX_EXTRAS)) {
            throw new BadRequestException("Mỗi project có tối đa " + MAX_EXTRAS + " file bổ trợ.");
        }
        List<PracticeDraftFile> all = files(placed);
        if (all.size() > MAX_FILES) throw new BadRequestException("Một đề có tối đa " + MAX_FILES + " file.");
        // Counted apart: students never download the answers.
        long answers = placed.stream().map(PracticeDraftProject::answer).filter(Objects::nonNull).mapToLong(PracticeDraftFile::size).sum();
        long given = all.stream().mapToLong(PracticeDraftFile::size).sum() - answers;
        if (Math.max(answers, given) > PracticeFileService.MAX_PACKAGE) {
            throw new BadRequestException((given > PracticeFileService.MAX_PACKAGE ? "File gốc và file bổ trợ" : "File đáp án")
                    + " của cả đề cộng lại lớn hơn " + (PracticeFileService.MAX_PACKAGE >> 20) + " MB.");
        }
        return placed;
    }

    static List<PracticeDraftProject> without(List<PracticeDraftProject> projects, String fileId) {
        requireStored(projects, fileId);
        return projects.stream().map(p -> files(p, is(p.starter(), fileId) ? null : p.starter(), is(p.answer(), fileId) ? null : p.answer(),
                p.extras().stream().filter(x -> !is(x, fileId)).toList())).toList();
    }

    static void requireStored(List<PracticeDraftProject> projects, String fileId) {
        if (files(projects).stream().noneMatch(f -> is(f, fileId))) throw new ResourceNotFoundException("Không tìm thấy file này trong đề.");
    }

    static List<PracticeDraftFile> files(List<PracticeDraftProject> projects) {
        return projects.stream().flatMap(p -> Stream.concat(Stream.of(p.starter(), p.answer()).filter(Objects::nonNull), p.extras().stream())).toList();
    }

    private static boolean is(PracticeDraftFile file, String id) {
        return file != null && file.id().equals(id);
    }

    /** Suggestions compare starter with answer, so they go when either changes. */
    private static PracticeDraftProject files(PracticeDraftProject p, PracticeDraftFile starter, PracticeDraftFile answer,
                                              List<PracticeDraftFile> extras) {
        boolean same = Objects.equals(starter, p.starter()) && Objects.equals(answer, p.answer());
        return new PracticeDraftProject(p.id(), p.title(), starter, answer, extras, p.tasks(), same ? p.suggestions() : List.of());
    }

    // ---------- trial run ----------

    static List<PracticeTrialProject> results(List<PracticeDraftProject> projects, List<PracticeTrialProjectResult> sent) {
        Set<String> ids = new HashSet<>();
        return list(sent, MAX_PROJECTS, "Kết quả chạy thử có quá nhiều project.").stream().map(r -> {
            requireId(r.projectId(), ids, "project");
            PracticeDraftProject project = projects.stream().filter(p -> p.id().equals(r.projectId())).findFirst()
                    .orElseThrow(() -> new BadRequestException("Kết quả chạy thử có project không thuộc đề này."));
            Set<String> taskIds = new HashSet<>();
            return new PracticeTrialProject(r.projectId(), list(r.tasks(), MAX_TASKS_PER_PROJECT, "Kết quả chạy thử có quá nhiều nhiệm vụ.")
                    .stream().map(t -> {
                        requireId(t.taskId(), taskIds, "nhiệm vụ");
                        if (project.tasks().stream().noneMatch(x -> x.id().equals(t.taskId()))) {
                            throw new BadRequestException("Kết quả chạy thử có nhiệm vụ không thuộc đề này.");
                        }
                        return new PracticeTrialTask(t.taskId(), t.answerPasses(), t.starterPasses(),
                                t.hint() == null ? null : text(t.hint(), "gợi ý khi sai", SHORT_TEXT));
                    }).toList());
        }).toList();
    }

    /** The projects with the suggestions of the trial run; a project that was not in it keeps its own. */
    static List<PracticeDraftProject> suggest(List<PracticeDraftProject> projects, List<PracticeTrialProjectResult> sent) {
        return projects.stream().map(p -> sent.stream().filter(r -> r.projectId().equals(p.id())).findFirst()
                .map(r -> new PracticeDraftProject(p.id(), p.title(), p.starter(), p.answer(), p.extras(), p.tasks(),
                        list(r.suggestions(), MAX_SUGGESTIONS, "Một project có tối đa " + MAX_SUGGESTIONS + " gợi ý điều kiện chấm.").stream()
                                .map(s -> new PracticeDraftSuggestion(path(s.path()), op(s.op()), value(s.value()),
                                        text(s.before(), "giá trị trong file gốc", LONG_TEXT), text(s.hint(), "gợi ý khi sai", SHORT_TEXT)))
                                .toList()))
                .orElse(p)).toList();
    }

    // ---------- what a draft lacks ----------

    static int taskCount(List<PracticeDraftProject> projects) {
        return projects.stream().mapToInt(p -> p.tasks().size()).sum();
    }

    static List<String> missing(List<PracticeDraftProject> projects) {
        if (projects.isEmpty()) return List.of("Đề chưa có project nào.");
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < projects.size(); i++) {
            PracticeDraftProject p = projects.get(i);
            String project = "Project " + (i + 1) + ": ";
            if (p.starter() == null) missing.add(project + "chưa có file gốc.");
            if (p.answer() == null) missing.add(project + "chưa có file đáp án.");
            if (p.tasks().isEmpty()) missing.add(project + "chưa có nhiệm vụ nào.");
            for (int t = 0; t < p.tasks().size(); t++) {
                PracticeDraftTask task = p.tasks().get(t);
                String name = project + "nhiệm vụ " + (t + 1);
                if (task.text().isBlank()) missing.add(name + " chưa có đề bài.");
                if (task.checks().isEmpty()) missing.add(name + " chưa có điều kiện chấm.");
                else if (task.checks().stream().anyMatch(PracticeDraftRules::unfinished)) missing.add(name + " có điều kiện chấm chưa điền đủ.");
            }
        }
        return missing;
    }

    private static boolean unfinished(PracticeDraftCheck c) {
        return c.steps() != null ? c.steps().isEmpty() : c.path().isEmpty() || c.value() == null;
    }

    static String state(List<PracticeDraftProject> projects, PracticeDraftTrial trial) {
        if (!missing(projects).isEmpty()) return "draft";
        if (trial == null) return "untested";
        return projects.stream().allMatch(p -> p.tasks().stream().allMatch(t -> trial.projects().stream()
                .filter(r -> r.projectId().equals(p.id())).flatMap(r -> r.tasks().stream())
                .anyMatch(r -> r.taskId().equals(t.id()) && r.answerPasses() && !r.starterPasses()))) ? "ready" : "failed";
    }

    static void requireReady(String state) {
        switch (state) {
            case "ready" -> { }
            case "draft" -> throw new ConflictException("Đề còn thiếu nội dung nên chưa đưa lên cho học sinh được.");
            case "untested" -> throw new ConflictException("Chạy thử đề trên ERG Exam trước khi đưa lên cho học sinh.");
            default -> throw new ConflictException("Lần chạy thử gần nhất còn nhiệm vụ chưa đạt. Sửa đề rồi chạy thử lại.");
        }
    }
}
