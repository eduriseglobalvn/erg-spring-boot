package com.erg.ergspringboot.lms.internal.practice;

import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.instant;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.iso;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.timestamp;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsCallerPermissions;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.CreatePracticeDraftRequest;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraft;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftFile;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftProject;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftSummary;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeDraftTrial;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeTrialProject;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.PracticeTrialRequest;
import com.erg.ergspringboot.lms.internal.practice.PracticeDraftDtos.SavePracticeDraftRequest;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.storage.LocalPrivateObjectStorage;
import com.erg.ergspringboot.platform.storage.PrivateObjectStorage;
import com.erg.ergspringboot.utils.IdGenerator;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Exams a teacher writes on the web for the desktop app. The LMS cannot grade Office files: the app runs the trial and reports it here,
 * and only an exam whose trial passed goes to students. As in PracticeFileService, the object store is never called inside a transaction.
 * shortcut: a package is built in memory from one storage read per file; read them in parallel when exams have hundreds of files.
 */
@Service
public class PracticeDraftService {

    private static final int LIST_LIMIT = 500;
    private static final int MAX_CONTENT = 4 << 20;
    private static final Logger log = LoggerFactory.getLogger(PracticeDraftService.class);

    private static final String SUMMARY_SQL = """
            select d.id, d.exam_id, d.owner_id, d.title, d.app, d.course, d.minutes, d.pass_score, d.project_count, d.task_count, d.state,
                   d.published_at, d.published_current, d.updated_at,
                   coalesce((select u.full_name from users u where u.id = d.owner_id), '') as owner_name,
                   array(select distinct c.name from lms_practice_assignments a
                         join academic_classes c on c.tenant_id = a.tenant_id and c.id = a.class_id
                         where a.tenant_id = d.tenant_id and a.exam_id = d.exam_id and a.deleted_at is null order by c.name) as class_names
            """;

    private final JdbcTemplate jdbc;
    private final PrivateObjectStorage storage;
    private final PracticeFileService packages;
    private final LmsCallerPermissions permissions;
    private final ObjectMapper mapper;
    private final TransactionTemplate transaction;

    PracticeDraftService(JdbcTemplate jdbc, PrivateObjectStorage storage, PracticeFileService packages, LmsCallerPermissions permissions,
                         ObjectMapper mapper, @Qualifier("postgresTransactionManager") PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.packages = packages;
        this.permissions = permissions;
        this.mapper = mapper;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** What a write may change; everything else of the row follows from it. */
    private record Edit(String title, String course, int minutes, int passScore, List<PracticeDraftProject> projects, PracticeDraftTrial trial) {
        static Edit of(PracticeDraft d, List<PracticeDraftProject> projects, PracticeDraftTrial trial) {
            return new Edit(d.title(), d.course(), d.minutes(), d.passScore(), projects, trial);
        }
    }

    public List<PracticeDraftSummary> list(UserAccessContext access) {
        String filter = " from lms_practice_drafts d where d.tenant_id = ? and (? or d.owner_id = ?) order by d.updated_at desc, d.id desc limit ";
        return transaction.execute(status -> jdbc.query(SUMMARY_SQL + filter + LIST_LIMIT, (rs, i) -> summary(rs),
                access.tenantId(), seesAll(), access.userId()));
    }

    public PracticeDraft create(UserAccessContext access, CreatePracticeDraftRequest body) {
        if (body.app() == null || !PracticeAssignmentService.APPS.contains(body.app())) {
            throw new BadRequestException("Chọn Word, Excel hoặc PowerPoint.");
        }
        Edit edit = head(body.title(), body.course(), body.minutes(), body.passScore(), List.of(), null);
        String id = IdGenerator.newId();
        String examId = "mos-" + UUID.randomUUID().toString().replace("-", "");
        Instant now = Instant.now();
        return transaction.execute(status -> {
            jdbc.update("""
                    insert into lms_practice_drafts (tenant_id, id, exam_id, owner_id, title, app, course, minutes, pass_score, state,
                        project_count, task_count, version, content_version, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, 'draft', 0, 0, 1, 1, ?, ?)
                    """, access.tenantId(), id, examId, access.userId(), edit.title(), body.app(), edit.course(), edit.minutes(), edit.passScore(),
                    timestamp(now), timestamp(now));
            return load(access, id, false);
        });
    }

    public PracticeDraft get(UserAccessContext access, String id) {
        return transaction.execute(status -> load(access, id, false));
    }

    public PracticeDraft save(UserAccessContext access, String id, SavePracticeDraftRequest body) {
        return change(access, id, draft -> {
            if (!Objects.equals(body.version(), draft.version())) {
                throw new ConflictException("Đề này vừa được sửa ở nơi khác. Tải lại trang để lấy bản mới nhất.");
            }
            return head(body.title(), body.course(), body.minutes(), body.passScore(),
                    PracticeDraftRules.merge(draft.projects(), body.projects()), draft.trial());
        });
    }

    /** A published exam stays for the classes that have it. */
    public void delete(UserAccessContext access, String id) {
        List<PracticeDraftFile> files = transaction.execute(status -> {
            PracticeDraft draft = load(access, id, true);
            jdbc.update("delete from lms_practice_drafts where tenant_id = ? and id = ?", access.tenantId(), id);
            return PracticeDraftRules.files(draft.projects());
        });
        files.forEach(file -> discard(file.id()));
    }

    public PracticeDraft putFile(UserAccessContext access, String id, String projectId, String kind, String name, byte[] body) {
        PracticeDraft before = get(access, id);
        PracticeDraftFile file = new PracticeDraftFile(UUID.randomUUID().toString(),
                PracticeDraftRules.requireFile(before.app(), kind, name, body), body.length);
        PracticeDraftRules.place(before.projects(), projectId, kind, file); // refused before anything is stored
        storage.put(key(file.id()), body, "application/octet-stream");
        try {
            return change(access, id, draft -> Edit.of(draft, PracticeDraftRules.place(draft.projects(), projectId, kind, file), draft.trial()));
        } catch (RuntimeException failed) {
            discard(file.id());
            throw failed;
        }
    }

    public PracticeDraft deleteFile(UserAccessContext access, String id, String fileId) {
        return change(access, id, draft -> Edit.of(draft, PracticeDraftRules.without(draft.projects(), fileId), draft.trial()));
    }

    public byte[] file(UserAccessContext access, String id, String fileId) {
        PracticeDraftRules.requireStored(get(access, id).projects(), fileId);
        return bytes(fileId);
    }

    record DraftPackage(long contentVersion, byte[] body) { }

    /** For the trial run in the app, so with the answer files. */
    DraftPackage authorPackage(UserAccessContext access, String id) {
        PracticeDraft draft = get(access, id);
        return new DraftPackage(draft.contentVersion(), PracticeDraftPackage.build(draft, true, mapper, file -> bytes(file.id())));
    }

    public PracticeDraft trial(UserAccessContext access, String id, PracticeTrialRequest body) {
        return change(access, id, draft -> {
            if (!Objects.equals(body.contentVersion(), draft.contentVersion())) {
                throw new ConflictException("Đề đã được sửa sau khi bắt đầu chạy thử. Chạy thử lại với bản mới.");
            }
            List<PracticeTrialProject> results = PracticeDraftRules.results(draft.projects(), body.projects());
            PracticeDraftTrial trial = new PracticeDraftTrial(iso(Instant.now()), PracticeDraftRules.text(body.machine(), "tên máy", 120),
                    PracticeDraftRules.text(body.appVersion(), "phiên bản ERG Exam", 40), results);
            return Edit.of(draft, body.projects() == null ? draft.projects() : PracticeDraftRules.suggest(draft.projects(), body.projects()), trial);
        });
    }

    /** Puts the exam on the LMS without its answers. Classes that already have it get the new version the next time they start. */
    public PracticeDraft publish(UserAccessContext access, String id) {
        PracticeDraft draft = get(access, id);
        PracticeDraftRules.requireReady(draft.state());
        byte[] body = PracticeDraftPackage.build(draft, false, mapper, file -> bytes(file.id()));
        if (body.length > PracticeFileService.MAX_PACKAGE) {
            throw new BadRequestException("Đề lớn hơn " + (PracticeFileService.MAX_PACKAGE >> 20) + " MB. Bớt hoặc thu nhỏ file rồi thử lại.");
        }
        packages.publish(access, draft.examId(), draft.title(), draft.course(), draft.app(), draft.minutes(), draft.taskCount(),
                draft.passScore(), body);
        Instant now = Instant.now();
        return transaction.execute(status -> {
            // Changed while the package was being stored: what students have is then not the current draft.
            jdbc.update("""
                    update lms_practice_drafts set published_at = ?, published_current = (version = ?), version = version + 1, updated_at = ?
                    where tenant_id = ? and id = ?
                    """, timestamp(now), draft.version(), timestamp(now), access.tenantId(), id);
            return load(access, id, false);
        });
    }

    /** Edits the locked draft, then deletes the files nothing names any more. */
    private PracticeDraft change(UserAccessContext access, String id, Function<PracticeDraft, Edit> edit) {
        record Changed(PracticeDraft draft, List<PracticeDraftFile> dropped) { }
        Changed changed = transaction.execute(status -> {
            PracticeDraft before = load(access, id, true);
            Edit next = edit.apply(before);
            write(access, before, next);
            List<PracticeDraftFile> kept = PracticeDraftRules.files(next.projects());
            return new Changed(load(access, id, false), PracticeDraftRules.files(before.projects()).stream().filter(f -> !kept.contains(f)).toList());
        });
        changed.dropped().forEach(file -> discard(file.id()));
        return changed.draft();
    }

    private void write(UserAccessContext access, PracticeDraft before, Edit next) {
        boolean contentChanged = !content(before.projects()).equals(content(next.projects()));
        boolean changed = contentChanged || !before.title().equals(next.title()) || !before.course().equals(next.course())
                || before.minutes() != next.minutes() || before.passScore() != next.passScore();
        PracticeDraftTrial trial = contentChanged ? null : next.trial();
        String projects = mapper.writeValueAsString(next.projects());
        if (projects.getBytes(StandardCharsets.UTF_8).length > MAX_CONTENT) throw new BadRequestException("Nội dung đề quá dài. Chia thành nhiều đề.");
        jdbc.update("""
                update lms_practice_drafts set title = ?, course = ?, minutes = ?, pass_score = ?, projects = cast(? as jsonb),
                    trial = cast(? as jsonb), state = ?, project_count = ?, task_count = ?, version = version + 1,
                    content_version = content_version + ?, published_current = published_current and ?, updated_at = ?
                where tenant_id = ? and id = ?
                """, next.title(), next.course(), next.minutes(), next.passScore(), projects,
                trial == null ? null : mapper.writeValueAsString(trial), PracticeDraftRules.state(next.projects(), trial), next.projects().size(),
                PracticeDraftRules.taskCount(next.projects()), contentChanged ? 1 : 0, !changed, timestamp(Instant.now()),
                access.tenantId(), before.id());
    }

    /** What a trial run depends on: everything but the suggestions, which only help the teacher to write rules. */
    private static List<PracticeDraftProject> content(List<PracticeDraftProject> projects) {
        return projects.stream()
                .map(p -> new PracticeDraftProject(p.id(), p.title(), p.starter(), p.answer(), p.extras(), p.tasks(), List.of())).toList();
    }

    private static Edit head(String title, String course, Integer minutes, Integer passScore, List<PracticeDraftProject> projects,
                             PracticeDraftTrial trial) {
        return new Edit(PracticeDraftRules.required(title, "tên đề", 240), PracticeDraftRules.required(course, "môn", 120),
                PracticeDraftRules.number(minutes, 1, 600, "thời gian làm bài (phút)"),
                PracticeDraftRules.number(passScore, 0, PracticeAttemptService.MAX_SCORE, "điểm đạt"), projects, trial);
    }

    private boolean seesAll() {
        return permissions.hasAny("lms.manage", "*");
    }

    /** Somebody else's draft answers like one that does not exist. */
    private PracticeDraft load(UserAccessContext access, String id, boolean lock) {
        List<PracticeDraft> rows = jdbc.query(SUMMARY_SQL + """
                , d.projects, d.trial, d.version, d.content_version
                from lms_practice_drafts d where d.tenant_id = ? and d.id = ? and (? or d.owner_id = ?)
                """ + (lock ? "for update of d" : ""), (rs, i) -> draft(rs), access.tenantId(), id, seesAll(), access.userId());
        if (rows.isEmpty()) throw new ResourceNotFoundException("Không tìm thấy đề này.");
        return rows.getFirst();
    }

    private static PracticeDraftSummary summary(ResultSet rs) throws SQLException {
        return new PracticeDraftSummary(rs.getString("id"), rs.getString("exam_id"), rs.getString("title"), rs.getString("app"),
                rs.getString("course"), rs.getInt("minutes"), rs.getInt("pass_score"), rs.getInt("project_count"), rs.getInt("task_count"),
                rs.getString("state"), iso(instant(rs.getTimestamp("published_at"))), rs.getBoolean("published_current"),
                List.of((String[]) rs.getArray("class_names").getArray()), rs.getString("owner_name"), iso(instant(rs.getTimestamp("updated_at"))));
    }

    private PracticeDraft draft(ResultSet rs) throws SQLException {
        PracticeDraftSummary s = summary(rs);
        List<PracticeDraftProject> projects = mapper.readValue(rs.getString("projects"), new TypeReference<List<PracticeDraftProject>>() { });
        String trial = rs.getString("trial");
        return new PracticeDraft(s.id(), s.examId(), s.title(), s.app(), s.course(), s.minutes(), s.passScore(), s.projectCount(), s.taskCount(),
                s.state(), s.publishedAt(), s.publishedCurrent(), s.classNames(), s.ownerName(), s.updatedAt(), rs.getLong("version"),
                rs.getLong("content_version"), PracticeDraftRules.missing(projects), projects,
                trial == null ? null : mapper.readValue(trial, PracticeDraftTrial.class));
    }

    private static String key(String fileId) {
        return LocalPrivateObjectStorage.PRACTICE_PREFIX + "drafts/" + fileId;
    }

    /** Gone although the draft just named it: somebody replaced it in between. */
    private byte[] bytes(String fileId) {
        return storage.get(key(fileId)).orElseThrow(() -> new ConflictException("Đề vừa được sửa. Tải lại rồi thử lại."));
    }

    private void discard(String fileId) {
        try {
            storage.delete(key(fileId));
        } catch (RuntimeException ex) {
            log.warn("Discarding a practice draft file failed: {}", ex.getClass().getSimpleName());
        }
    }
}
