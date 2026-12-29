package com.erg.ergspringboot.lms.internal.practice;

import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraft;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftFile;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftProject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import tools.jackson.databind.ObjectMapper;

/**
 * Writes a draft in the exam format of the desktop app: exam.json, the documents next to it, the support files in one folder per
 * project. The same content always gives the same bytes, so publishing it again keeps the version students already downloaded.
 */
final class PracticeDraftPackage {

    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(1980, 1, 1, 0, 0);

    private PracticeDraftPackage() { }

    /** {@code answers}: with the answer files, for the author's trial run. Never for students. */
    static byte[] build(PracticeDraft draft, boolean answers, ObjectMapper mapper, Function<PracticeDraftFile, byte[]> bytes) {
        String extension = PracticeDraftRules.EXTENSIONS.get(draft.app());
        Set<String> taken = new HashSet<>();
        draft.projects().forEach(p -> taken.add(answerName(p, extension).toLowerCase(Locale.ROOT)));
        Map<String, PracticeDraftFile> files = new LinkedHashMap<>();
        List<Map<String, Object>> projects = new ArrayList<>();
        for (PracticeDraftProject p : draft.projects()) {
            Map<String, Object> project = new LinkedHashMap<>();
            project.put("id", p.id());
            project.put("title", p.title());
            String starter = p.starter() == null ? "" : starterName(p, extension, taken);
            project.put("file", starter);
            if (p.starter() != null) files.put(starter, p.starter());
            if (answers && p.answer() != null) {
                project.put("answer", answerName(p, extension));
                files.put(answerName(p, extension), p.answer());
            }
            project.put("extras", p.extras().stream().map(PracticeDraftFile::name).toList());
            p.extras().forEach(x -> files.put(p.id() + "/" + x.name(), x));
            project.put("tasks", p.tasks());
            projects.add(project);
        }
        Map<String, Object> exam = new LinkedHashMap<>();
        exam.put("id", draft.examId());
        exam.put("app", draft.app());
        exam.put("course", draft.course());
        exam.put("title", draft.title());
        exam.put("minutes", draft.minutes());
        exam.put("passScore", draft.passScore());
        exam.put("projects", projects);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            add(zip, "exam.json", mapper.writeValueAsBytes(exam));
            for (Map.Entry<String, PracticeDraftFile> file : files.entrySet()) add(zip, file.getKey(), bytes.apply(file.getValue()));
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return out.toByteArray();
    }

    private static void add(ZipOutputStream zip, String name, byte[] body) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTimeLocal(FIXED_TIME);
        zip.putNextEntry(entry);
        zip.write(body);
        zip.closeEntry();
    }

    private static String answerName(PracticeDraftProject p, String extension) {
        return p.id() + "-dap-an" + extension;
    }

    /** The student sees this name. The app wants it unique in the exam and different from the support files next to it. */
    private static String starterName(PracticeDraftProject p, String extension, Set<String> taken) {
        String original = p.starter().name();
        String base = slug(original.substring(0, original.length() - extension.length()));
        String name = base + extension;
        for (int n = 2; taken.contains(name) || isExtra(p, name); n++) name = base + "-" + n + extension;
        taken.add(name);
        return name;
    }

    private static boolean isExtra(PracticeDraftProject p, String name) {
        return p.extras().stream().anyMatch(x -> x.name().equalsIgnoreCase(name));
    }

    private static String slug(String name) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{Mn}+", "").toLowerCase(Locale.ROOT).replace('đ', 'd')
                .replaceAll("[^a-z0-9]+", "-");
        String slug = plain.substring(0, Math.min(60, plain.length())).replaceAll("^-|-$", "");
        if (slug.isEmpty()) return "bai-lam";
        return PracticeDraftRules.DEVICE_NAME.matcher(slug).find() ? "bai-" + slug : slug;
    }
}
