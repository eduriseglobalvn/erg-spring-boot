package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.StaffRef;
import com.erg.ergspringboot.ams.AmsViews.Minutes;
import com.erg.ergspringboot.ams.AmsViews.Movement;
import com.erg.ergspringboot.ams.AmsViews.MovementInput;
import com.erg.ergspringboot.ams.AssetOwnership;
import com.erg.ergspringboot.ams.AssetStatus;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.internal.drive.DriveFiles;
import com.erg.ergspringboot.ams.internal.drive.DriveFiles.DriveFile;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsContract;
import com.erg.ergspringboot.ams.persistence.AmsContractRepository;
import com.erg.ergspringboot.ams.persistence.AmsMinutes;
import com.erg.ergspringboot.ams.persistence.AmsMinutesRepository;
import com.erg.ergspringboot.ams.persistence.AmsMovement;
import com.erg.ergspringboot.ams.persistence.AmsMovementItem;
import com.erg.ergspringboot.ams.persistence.AmsMovementItemRepository;
import com.erg.ergspringboot.ams.persistence.AmsMovementRepository;
import com.erg.ergspringboot.ams.persistence.AmsRoom;
import com.erg.ergspringboot.ams.persistence.AmsRoomRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handover, recall, transfer and lend. A movement is a document first (draft, approval, installing) and only changes
 * the assets when it is signed: signature image to the private bucket, minutes PDF to Drive, then the assets move and
 * each gets a history row. A movement may only be made for assets that sit in no other open movement, which is also
 * what makes a resent create harmless.
 */
@Service
public class MovementService {

    static final int MAX_ASSETS = 500;
    private static final String[] KINDS = {"handover", "recall", "transfer", "lend"};
    private static final Set<String> OPEN = Set.of("draft", "pending_approval", "approved", "installing");
    private static final String STORE = "Kho ERG";

    private final AmsMovementRepository movements;
    private final AmsMovementItemRepository items;
    private final StaffDirectory staff;
    private final AmsMinutesRepository minutes;
    private final AmsAssetRepository assets;
    private final AmsRoomRepository rooms;
    private final AmsContractRepository contracts;
    private final EducationUnitRepository schools;
    private final CodeGenerator codes;
    private final EventRecorder recorder;
    private final TaskService tasks;
    private final ActivityLog activity;
    private final PhotoService photos;
    private final DriveFiles drive;
    private final AmsActors actors;
    private final Clock clock;

    MovementService(AmsMovementRepository movements, AmsMovementItemRepository items, AmsMinutesRepository minutes,
            AmsAssetRepository assets, AmsRoomRepository rooms, AmsContractRepository contracts,
            EducationUnitRepository schools, CodeGenerator codes, EventRecorder recorder, TaskService tasks,
            ActivityLog activity, PhotoService photos, DriveFiles drive, AmsActors actors, Clock clock,
            StaffDirectory staff) {
        this.staff = staff;
        this.movements = movements;
        this.items = items;
        this.minutes = minutes;
        this.assets = assets;
        this.rooms = rooms;
        this.contracts = contracts;
        this.schools = schools;
        this.codes = codes;
        this.recorder = recorder;
        this.tasks = tasks;
        this.activity = activity;
        this.photos = photos;
        this.drive = drive;
        this.actors = actors;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Movement> list(Actor actor, String kind) {
        List<AmsMovement> rows = kind == null || kind.isBlank()
                ? movements.findTop500ByTenantIdOrderByCreatedAtDesc(actor.tenantId())
                : movements.findTop500ByTenantIdAndKindOrderByCreatedAtDesc(actor.tenantId(), Wire.of(kind, KINDS));
        return views(actor, rows, false);
    }

    @Transactional(readOnly = true)
    public Movement get(Actor actor, String id) {
        return views(actor, List.of(find(actor, id)), true).get(0);
    }

    @Transactional(readOnly = true)
    public List<Minutes> minutes(Actor actor) {
        return minutes.findTop500ByTenantIdOrderByCreatedAtDesc(actor.tenantId()).stream()
                .map(m -> new Minutes(m.getId(), m.getCode(), m.getMovementId(), m.getTitle(), m.getSignedAt(),
                        m.getSignerName(), m.getFileUrl())).toList();
    }

    @Transactional
    public Movement create(Actor actor, MovementInput in) {
        if (in == null || in.kind() == null || in.assetIds() == null || in.assetIds().isEmpty()) {
            throw AmsException.invalid("Cần loại phiếu và ít nhất một tài sản");
        }
        String kind = Wire.of(in.kind(), KINDS);
        Set<String> ids = new LinkedHashSet<>(in.assetIds());
        if (ids.size() > MAX_ASSETS) throw AmsException.invalid("Tối đa " + MAX_ASSETS + " tài sản mỗi phiếu");
        List<AmsAsset> found = assets.findByTenantIdAndIdIn(actor.tenantId(), ids);
        if (found.size() != ids.size()) throw AmsException.notFound("AMS_ASSET_NOT_FOUND", "Có tài sản không tồn tại trong danh sách chọn");
        if (!items.findAssetIdsInOpenMovements(actor.tenantId(), ids).isEmpty()) {
            throw AmsException.conflict("AMS_ASSET_IN_MOVEMENT", "Có tài sản đang nằm trong một phiếu khác chưa hoàn tất");
        }
        EducationUnit school = in.schoolId() == null ? null : schools.findByIdAndTenantId(in.schoolId(), actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_SCHOOL_NOT_FOUND", "Không tìm thấy trường"));
        AmsRoom room = in.roomId() == null ? null : rooms.findByIdAndTenantId(in.roomId(), actor.tenantId())
                .orElseThrow(() -> AmsException.invalid("Phòng máy không tồn tại"));
        if (room != null && (school == null || !room.getSchoolId().equals(school.getId()))) {
            throw AmsException.invalid("Phòng máy không thuộc trường đã chọn");
        }
        AmsContract contract = in.contractId() == null ? null : contracts.findByIdAndTenantId(in.contractId(), actor.tenantId())
                .orElseThrow(() -> AmsException.invalid("Hợp đồng không tồn tại"));
        if (contract != null && (school == null || !contract.getSchoolId().equals(school.getId()))) {
            throw AmsException.invalid("Hợp đồng không thuộc trường đã chọn");
        }
        requireLive(kind, contract);
        StaffRef borrower = "lend".equals(kind) && AssetService.blankToNull(in.toUserId()) != null
                ? staff.require(actor, in.toUserId().trim()) : null;
        String toName = borrower != null ? borrower.fullName()
                : AssetService.blankToNull(AssetService.limit(in.toName(), 255, "Người nhận"));
        requireShape(kind, school, toName);
        for (AmsAsset a : found) requireAssetFits(kind, a, school);

        String from = fromLabel(found, actor);
        String to = switch (kind) {
            case "recall" -> STORE;
            case "lend" -> toName;
            default -> school.getName() + (room == null ? "" : " · " + room.getName());
        };
        OffsetDateTime now = OffsetDateTime.now(clock);
        AmsMovement m = new AmsMovement();
        m.setTenantId(actor.tenantId());
        m.setCode(codes.yearly(actor.tenantId(), "movement", "PX", now.atZoneSameInstant(AssetMapper.VIETNAM).getYear()));
        m.setKind(kind);
        m.setStatus("draft");
        m.setSchoolId(school == null ? commonSchool(found) : school.getId());
        m.setRoomId(room == null ? null : room.getId());
        m.setContractId(contract == null ? null : contract.getId());
        m.setToName(toName);
        m.setToUserId(borrower == null ? null : borrower.id());
        m.setFromLabel(from);
        m.setToLabel(to);
        m.setNote(AssetService.blankToNull(in.note()));
        m.setCreatedBy(actor.userId());
        m.setCreatedByName(actors.nameOf(actor));
        movements.save(m);
        items.saveAll(ids.stream().map(assetId -> {
            AmsMovementItem item = new AmsMovementItem();
            item.setTenantId(actor.tenantId());
            item.setMovementId(m.getId());
            item.setAssetId(assetId);
            return item;
        }).toList());
        if ("handover".equals(kind)) {
            tasks.open(actor, "install", "Lắp " + ids.size() + " máy theo phiếu " + m.getCode(), m.getSchoolId(), null, m.getId());
        }
        activity.record(actor, "movement.create", "movement", m.getId(), "Tạo phiếu " + m.getCode() + " (" + kind + ")");
        return get(actor, m.getId());
    }

    /** draft to pending_approval to approved to installing, or cancelled while still open. Repeating the current status is a no-op. */
    @Transactional
    public Movement changeStatus(Actor actor, String id, String target) {
        AmsMovement m = find(actor, id);
        String to = Wire.of(target, "pending_approval", "approved", "installing", "cancelled");
        if (to.equals(m.getStatus())) return get(actor, id);
        boolean allowed = switch (to) {
            case "pending_approval" -> "draft".equals(m.getStatus());
            case "approved" -> "pending_approval".equals(m.getStatus());
            case "installing" -> "approved".equals(m.getStatus());
            default -> OPEN.contains(m.getStatus());
        };
        if (!allowed) throw stateConflict(m);
        m.setStatus(to);
        movements.save(m);
        if ("cancelled".equals(to)) tasks.close(actor.tenantId(), "install", m.getId());
        activity.record(actor, "movement." + to, "movement", id, "Phiếu " + m.getCode() + " sang " + to);
        return get(actor, id);
    }

    /**
     * Signs an approved or installing movement: the signature image goes to the private bucket, the optional minutes PDF to
     * Drive (so Drive must be configured when one is sent; checked before anything changes), and the assets move.
     * The Drive call happens inside this transaction; a later rollback leaves an unreferenced file in the AMS folder.
     */
    @Transactional
    public Movement sign(Actor actor, String id, String signerName, byte[] signature, byte[] minutesPdf) {
        AmsMovement m = find(actor, id);
        if (!"approved".equals(m.getStatus()) && !"installing".equals(m.getStatus())) throw stateConflict(m);
        String signer = AssetService.blankToNull(AssetService.limit(signerName, 255, "Người ký"));
        if (signer == null) throw AmsException.invalid("Cần tên người ký");
        if (minutesPdf != null) {
            Documents.requirePdf(minutesPdf);
            if (!drive.configured()) {
                throw new AmsException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "AMS_DRIVE_NOT_CONFIGURED",
                        "Chưa cấu hình Google Drive để lưu tài liệu");
            }
        }
        List<AmsMovementItem> lines = items.findByTenantIdAndMovementId(actor.tenantId(), id);
        List<AmsAsset> found = assets.findByTenantIdAndIdIn(actor.tenantId(), lines.stream().map(AmsMovementItem::getAssetId).toList());
        EducationUnit school = m.getSchoolId() == null || "recall".equals(m.getKind()) ? null
                : schools.findByIdAndTenantId(m.getSchoolId(), actor.tenantId()).orElseThrow();
        for (AmsAsset a : found) requireAssetFits(m.getKind(), a, school);

        AmsContract contract = m.getContractId() == null ? null
                : contracts.findByIdAndTenantId(m.getContractId(), actor.tenantId()).orElse(null);
        requireLive(m.getKind(), contract);
        // Nothing can refuse the slip from here on, so the signature is not left behind in the bucket.
        String signatureKey = photos.putObject(actor.tenantId(), signature);
        OffsetDateTime now = OffsetDateTime.now(clock);
        LocalDate today = now.atZoneSameInstant(AssetMapper.VIETNAM).toLocalDate();
        for (AmsAsset a : found) {
            applyMove(m, a, contract, today);
            Books.syncDisposal(a, today);
        }
        assets.saveAll(found);
        recorder.recordAll(actor, found, EventKind.MOVED, moveTitle(m), m.getCode());

        m.setStatus("signed");
        m.setSignedAt(now);
        m.setSignerName(signer);
        m.setSignatureKey(signatureKey);
        movements.save(m);

        AmsMinutes doc = new AmsMinutes();
        doc.setTenantId(actor.tenantId());
        doc.setCode(codes.yearly(actor.tenantId(), "minutes", "BB", now.atZoneSameInstant(AssetMapper.VIETNAM).getYear()));
        doc.setMovementId(m.getId());
        String place = "recall".equals(m.getKind()) ? m.getFromLabel() : m.getToLabel();
        doc.setTitle("Biên bản " + verb(m.getKind()) + " " + found.size() + " thiết bị · " + place);
        doc.setSignedAt(now);
        doc.setSignerName(signer);
        if (minutesPdf != null) {
            DriveFile file = drive.upload(doc.getCode() + ".pdf", "application/pdf", minutesPdf,
                    YearMonth.from(now.atZoneSameInstant(AssetMapper.VIETNAM)));
            doc.setDriveFileId(file.id());
            doc.setFileUrl(file.webViewLink());
        }
        minutes.save(doc);
        tasks.close(actor.tenantId(), "install", m.getId());
        activity.record(actor, "movement.sign", "movement", id, "Ký phiếu " + m.getCode() + ", " + found.size() + " thiết bị");
        return get(actor, id);
    }

    /** Nothing is handed over under a contract that has ended; taking machines back stays possible. */
    private static void requireLive(String kind, AmsContract contract) {
        boolean handsOver = "handover".equals(kind) || "transfer".equals(kind);
        if (handsOver && contract != null && "ended".equals(contract.getStatus())) {
            throw AmsException.conflict("AMS_CONTRACT_ENDED", "Hợp đồng " + contract.getCode() + " đã kết thúc");
        }
    }

    private static void requireShape(String kind, EducationUnit school, String toName) {
        switch (kind) {
            case "handover", "transfer" -> {
                if (school == null) throw AmsException.invalid("Cần chọn trường nhận");
            }
            case "lend" -> {
                if (toName == null) throw AmsException.invalid("Cần tên người mượn");
            }
            default -> { }
        }
    }

    /** The asset must be in the state the kind starts from; checked at create and again at signing. */
    private static void requireAssetFits(String kind, AmsAsset a, EducationUnit school) {
        String status = a.getStatus();
        boolean fits = switch (kind) {
            case "handover", "lend" -> AssetStatus.IN_STOCK.wire().equals(status);
            case "recall" -> Set.of("deployed", "in_repair", "lent").contains(status);
            default -> "deployed".equals(status) && school != null && !school.getId().equals(a.getSchoolId());
        };
        if (!fits) {
            throw AmsException.conflict("AMS_ASSET_STATE", "Tài sản " + a.getCode() + " không ở trạng thái phù hợp cho phiếu này");
        }
    }

    private static void applyMove(AmsMovement m, AmsAsset a, AmsContract contract, LocalDate today) {
        switch (m.getKind()) {
            case "handover" -> {
                a.setStatus(AssetStatus.DEPLOYED.wire());
                a.setSchoolId(m.getSchoolId());
                a.setRoomId(m.getRoomId());
                a.setSeatNo(null);
                a.setContractId(m.getContractId());
                StaffDirectory.hold(a, null, null);
                if (a.getAcceptanceDate() == null) a.setAcceptanceDate(today);
                if (contract != null) a.setOwnership(ownership(contract.getKind()));
            }
            case "recall" -> {
                a.setStatus(AssetStatus.IN_STOCK.wire());
                a.setSchoolId(null);
                a.setRoomId(null);
                a.setSeatNo(null);
                a.setContractId(null);
                StaffDirectory.hold(a, null, null);
                releaseOwnership(a);
            }
            case "transfer" -> {
                a.setSchoolId(m.getSchoolId());
                a.setRoomId(m.getRoomId());
                a.setSeatNo(null);
                a.setContractId(m.getContractId());
                if (contract != null) a.setOwnership(ownership(contract.getKind()));
                else releaseOwnership(a);
            }
            default -> {
                a.setStatus(AssetStatus.LENT.wire());
                StaffDirectory.hold(a, m.getToUserId(), m.getToName());
            }
        }
    }

    /** Back without a contract, a machine is no longer under partnership or rental; a sold one stays sold. */
    private static void releaseOwnership(AmsAsset a) {
        if (!AssetOwnership.SOLD.wire().equals(a.getOwnership())) a.setOwnership(AssetOwnership.UNASSIGNED.wire());
    }

    private static String ownership(String contractKind) {
        return ("sale".equals(contractKind) ? AssetOwnership.SOLD : AssetOwnership.parse(contractKind)).wire();
    }

    private static String moveTitle(AmsMovement m) {
        return switch (m.getKind()) {
            case "handover" -> "Bàn giao cho " + m.getToLabel();
            case "recall" -> "Thu hồi từ " + m.getFromLabel() + " về kho";
            case "transfer" -> "Điều chuyển từ " + m.getFromLabel() + " sang " + m.getToLabel();
            default -> "Cho mượn: " + m.getToLabel();
        };
    }

    private static String verb(String kind) {
        return switch (kind) {
            case "handover" -> "bàn giao";
            case "recall" -> "thu hồi";
            case "transfer" -> "điều chuyển";
            default -> "cho mượn";
        };
    }

    private String fromLabel(List<AmsAsset> found, Actor actor) {
        Map<String, String> names = schools.findByTenantIdOrderByNameAsc(actor.tenantId()).stream()
                .collect(Collectors.toMap(EducationUnit::getId, EducationUnit::getName, (x, y) -> x));
        Set<String> labels = found.stream().map(a -> a.getSchoolId() == null ? STORE : names.getOrDefault(a.getSchoolId(), STORE))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return labels.size() == 1 ? labels.iterator().next() : "Nhiều nơi";
    }

    private static String commonSchool(List<AmsAsset> found) {
        Set<String> ids = found.stream().map(AmsAsset::getSchoolId).collect(Collectors.toSet());
        return ids.size() == 1 ? ids.iterator().next() : null;
    }

    private List<Movement> views(Actor actor, List<AmsMovement> rows, boolean withSignature) {
        if (rows.isEmpty()) return List.of();
        List<String> ids = rows.stream().map(AmsMovement::getId).toList();
        Map<String, Long> counts = items.findByTenantIdAndMovementIdIn(actor.tenantId(), ids).stream()
                .collect(Collectors.groupingBy(AmsMovementItem::getMovementId, Collectors.counting()));
        Map<String, String> minuteIds = minutes.findByTenantIdAndMovementIdIn(actor.tenantId(), ids).stream()
                .collect(Collectors.toMap(AmsMinutes::getMovementId, AmsMinutes::getId));
        List<Movement> out = new ArrayList<>(rows.size());
        for (AmsMovement m : rows) {
            String url = withSignature && m.getSignatureKey() != null ? photos.presign(m.getSignatureKey()) : null;
            out.add(new Movement(m.getId(), m.getCode(), m.getKind(), m.getStatus(), m.getFromLabel(), m.getToLabel(),
                    m.getSchoolId(), counts.getOrDefault(m.getId(), 0L).intValue(), m.getCreatedAt(), m.getCreatedByName(),
                    minuteIds.get(m.getId()), url));
        }
        return out;
    }

    private AmsMovement find(Actor actor, String id) {
        return movements.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_MOVEMENT_NOT_FOUND", "Không tìm thấy phiếu"));
    }

    private static AmsException stateConflict(AmsMovement m) {
        return AmsException.conflict("AMS_MOVEMENT_STATE", "Phiếu " + m.getCode() + " đang ở trạng thái " + m.getStatus()
                + ", không thực hiện được bước này");
    }
}
