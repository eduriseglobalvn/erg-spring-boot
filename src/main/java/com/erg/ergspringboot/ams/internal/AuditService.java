package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.AuditRound;
import com.erg.ergspringboot.ams.AmsViews.AuditRoundInput;
import com.erg.ergspringboot.ams.AmsViews.AuditScanInput;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsAuditRound;
import com.erg.ergspringboot.ams.persistence.AmsAuditRoundRepository;
import com.erg.ergspringboot.ams.persistence.AmsAuditScan;
import com.erg.ergspringboot.ams.persistence.AmsAuditScanRepository;
import com.erg.ergspringboot.ams.persistence.AmsRoomRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stocktaking per school. A round fixes how many machines are expected (deployed or in repair at the school when it is
 * planned); scanning a code marks it found, a code that belongs elsewhere or nowhere counts as extra. One scan per code
 * and round, so a resent scan changes nothing. Missing is only known once the round is done.
 */
@Service
public class AuditService {

    private static final List<String> EXPECTED_STATUSES = List.of("deployed", "in_repair");

    private final AmsAuditRoundRepository rounds;
    private final AmsAuditScanRepository scans;
    private final AmsAssetRepository assets;
    private final AmsRoomRepository rooms;
    private final EducationUnitRepository schools;
    private final CodeGenerator codes;
    private final EventRecorder recorder;
    private final TaskService tasks;
    private final ActivityLog activity;

    AuditService(AmsAuditRoundRepository rounds, AmsAuditScanRepository scans, AmsAssetRepository assets,
            AmsRoomRepository rooms, EducationUnitRepository schools, CodeGenerator codes, EventRecorder recorder,
            TaskService tasks, ActivityLog activity) {
        this.rounds = rounds;
        this.scans = scans;
        this.assets = assets;
        this.rooms = rooms;
        this.schools = schools;
        this.codes = codes;
        this.recorder = recorder;
        this.tasks = tasks;
        this.activity = activity;
    }

    @Transactional(readOnly = true)
    public List<AuditRound> list(Actor actor) {
        return views(actor, rounds.findByTenantIdOrderByDueDateDescCodeDesc(actor.tenantId()));
    }

    @Transactional(readOnly = true)
    public AuditRound get(Actor actor, String id) {
        return views(actor, List.of(find(actor, id))).get(0);
    }

    /** A school with a round still open gets that round back (a resend, or a second click). */
    @Transactional
    public AuditRound create(Actor actor, AuditRoundInput in) {
        if (in == null || in.schoolId() == null || in.dueDate() == null) throw AmsException.invalid("Cần trường và hạn kiểm kê");
        EducationUnit school = schools.findByIdAndTenantId(in.schoolId(), actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_SCHOOL_NOT_FOUND", "Không tìm thấy trường"));
        var open = rounds.findByTenantIdOrderByDueDateDescCodeDesc(actor.tenantId()).stream()
                .filter(r -> r.getSchoolId().equals(school.getId()) && !"done".equals(r.getStatus())).findFirst();
        if (open.isPresent()) return get(actor, open.get().getId());
        AmsAuditRound round = new AmsAuditRound();
        round.setTenantId(actor.tenantId());
        round.setCode(codes.yearly(actor.tenantId(), "audit", "KK", in.dueDate().getYear()));
        round.setSchoolId(school.getId());
        round.setStatus("planned");
        round.setDueDate(in.dueDate());
        round.setExpected(assets.findByTenantIdAndSchoolIdAndStatusIn(actor.tenantId(), school.getId(), EXPECTED_STATUSES).size());
        round.setCreatedBy(actor.userId());
        rounds.save(round);
        tasks.open(actor, "audit", "Kiểm kê " + school.getName(), school.getId(),
                in.dueDate().atTime(LocalTime.of(17, 0)).atZone(AssetMapper.VIETNAM).toOffsetDateTime(), round.getId());
        activity.record(actor, "audit.create", "audit_round", round.getId(), "Lập đợt kiểm kê " + round.getCode());
        return get(actor, round.getId());
    }

    @Transactional
    public AuditRound scan(Actor actor, AuditScanInput in) {
        if (in == null || in.roundId() == null || in.assetCode() == null || in.assetCode().isBlank()) {
            throw AmsException.invalid("Cần đợt kiểm kê và mã tài sản");
        }
        AmsAuditRound round = find(actor, in.roundId());
        if ("done".equals(round.getStatus())) throw AmsException.conflict("AMS_AUDIT_ROUND_DONE", "Đợt kiểm kê đã kết thúc");
        if (in.roomId() != null && rooms.findByIdAndTenantId(in.roomId(), actor.tenantId())
                .filter(r -> round.getSchoolId().equals(r.getSchoolId())).isEmpty()) {
            throw AmsException.invalid("Phòng máy không tồn tại");
        }
        String code = in.assetCode().trim();
        AmsAsset asset = assets.findByTenantIdAndCode(actor.tenantId(), code.toUpperCase(Locale.ROOT))
                .or(() -> assets.findByTenantIdAndQrToken(actor.tenantId(), code)).orElse(null);
        String key = asset == null ? code.toUpperCase(Locale.ROOT) : asset.getCode();
        if (scans.findByRoundIdAndAssetCode(round.getId(), key).isPresent()) return get(actor, round.getId());
        AmsAuditScan scan = new AmsAuditScan();
        scan.setTenantId(actor.tenantId());
        scan.setRoundId(round.getId());
        scan.setRoomId(in.roomId());
        scan.setAssetCode(key.length() > 64 ? key.substring(0, 64) : key);
        scan.setAssetId(asset == null ? null : asset.getId());
        boolean found = asset != null && round.getSchoolId().equals(asset.getSchoolId())
                && EXPECTED_STATUSES.contains(asset.getStatus());
        scan.setOutcome(found ? "found" : "extra");
        scan.setScannedBy(actor.userId());
        scans.save(scan);
        if ("planned".equals(round.getStatus())) {
            round.setStatus("in_progress");
            rounds.save(round);
        }
        if (asset != null) {
            recorder.record(actor, asset, EventKind.AUDITED, (found ? "Kiểm kê, có mặt: " : "Kiểm kê, ngoài danh sách: ") + round.getCode(),
                    round.getCode());
        }
        return get(actor, round.getId());
    }

    @Transactional
    public AuditRound finish(Actor actor, String id) {
        AmsAuditRound round = find(actor, id);
        if ("done".equals(round.getStatus())) return get(actor, id);
        round.setStatus("done");
        rounds.save(round);
        tasks.close(actor.tenantId(), "audit", id);
        activity.record(actor, "audit.finish", "audit_round", id, "Kết thúc đợt kiểm kê " + round.getCode());
        return get(actor, id);
    }

    private List<AuditRound> views(Actor actor, List<AmsAuditRound> rows) {
        if (rows.isEmpty()) return List.of();
        Map<String, String> names = new HashMap<>();
        schools.findByTenantIdOrderByNameAsc(actor.tenantId()).forEach(s -> names.put(s.getId(), s.getName()));
        Map<String, List<AmsAuditScan>> byRound = scans.findByTenantIdAndRoundIdIn(actor.tenantId(),
                rows.stream().map(AmsAuditRound::getId).toList()).stream().collect(Collectors.groupingBy(AmsAuditScan::getRoundId));
        return rows.stream().map(r -> {
            List<AmsAuditScan> own = byRound.getOrDefault(r.getId(), List.of());
            int found = (int) own.stream().filter(s -> "found".equals(s.getOutcome())).count();
            int extra = own.size() - found;
            int missing = "done".equals(r.getStatus()) ? Math.max(0, r.getExpected() - found) : 0;
            return new AuditRound(r.getId(), r.getCode(), r.getSchoolId(), names.get(r.getSchoolId()), r.getStatus(),
                    r.getExpected(), found, missing, extra, r.getDueDate());
        }).toList();
    }

    private AmsAuditRound find(Actor actor, String id) {
        return rounds.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_AUDIT_ROUND_NOT_FOUND", "Không tìm thấy đợt kiểm kê"));
    }
}
