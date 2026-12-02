package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.CaptureRow;
import com.erg.ergspringboot.ams.AmsViews.CaptureRowInput;
import com.erg.ergspringboot.ams.AmsViews.CaptureSession;
import com.erg.ergspringboot.ams.AmsViews.CreateCaptureSession;
import com.erg.ergspringboot.ams.CaptureResult;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsCaptureRow;
import com.erg.ergspringboot.ams.persistence.AmsCaptureRowRepository;
import com.erg.ergspringboot.ams.persistence.AmsCaptureSession;
import com.erg.ergspringboot.ams.persistence.AmsCaptureSessionRepository;
import com.erg.ergspringboot.ams.persistence.AmsRoom;
import com.erg.ergspringboot.ams.persistence.AmsRoomRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Room scan sessions: machines report host, serial and board UUID, and each is matched to the room book. */
@Service
public class CaptureService {

    static final Duration LIFETIME = Duration.ofHours(48);
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AmsCaptureSessionRepository sessions;
    private final AmsCaptureRowRepository rows;
    private final AmsRoomRepository rooms;
    private final AmsAssetRepository assets;
    private final EducationUnitRepository schools;
    private final EventRecorder recorder;
    private final ActivityLog activity;
    private final Clock clock;

    CaptureService(AmsCaptureSessionRepository sessions, AmsCaptureRowRepository rows, AmsRoomRepository rooms,
            AmsAssetRepository assets, EducationUnitRepository schools, EventRecorder recorder, ActivityLog activity, Clock clock) {
        this.sessions = sessions;
        this.rows = rows;
        this.rooms = rooms;
        this.assets = assets;
        this.schools = schools;
        this.recorder = recorder;
        this.activity = activity;
        this.clock = clock;
    }

    @Transactional
    public CaptureSession create(Actor actor, CreateCaptureSession command) {
        if (command == null || command.roomId() == null) throw AmsException.invalid("Cần chọn phòng máy");
        AmsRoom room = rooms.findByIdAndTenantId(command.roomId(), actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_ROOM_NOT_FOUND", "Không tìm thấy phòng máy"));
        if (command.schoolId() != null && !command.schoolId().equals(room.getSchoolId())) {
            throw AmsException.invalid("Phòng máy không thuộc trường đã chọn");
        }
        AmsCaptureSession session = new AmsCaptureSession();
        session.setTenantId(actor.tenantId());
        session.setCode("TP-" + initials(room.getName()) + "-" + randomSuffix());
        session.setSchoolId(room.getSchoolId());
        session.setRoomId(room.getId());
        session.setExpiresAt(OffsetDateTime.now(clock).plus(LIFETIME));
        session.setCreatedBy(actor.userId());
        sessions.save(session);
        activity.record(actor, "capture.create", "capture_session", session.getId(), "Mở phiên quét " + session.getCode());
        return view(actor, session);
    }

    /** One row per host: a machine reporting again replaces its earlier row. */
    @Transactional
    public CaptureSession report(Actor actor, String sessionId, CaptureRowInput input) {
        AmsCaptureSession session = find(actor, sessionId);
        if (session.getExpiresAt().isBefore(OffsetDateTime.now(clock))) {
            throw new AmsException(org.springframework.http.HttpStatus.GONE, "AMS_CAPTURE_EXPIRED", "Phiên quét đã hết hạn");
        }
        if (input == null || input.hostName() == null || input.hostName().isBlank()) {
            throw AmsException.invalid("Cần tên máy");
        }
        String host = AssetService.limit(input.hostName(), 128, "Tên máy");
        String serial = AssetService.blankToNull(AssetService.limit(input.serial(), 128, "Serial"));
        String uuid = AssetService.blankToNull(AssetService.limit(input.boardUuid(), 64, "Board UUID"));
        Integer seat = CaptureMatcher.seatOf(host, input.seatNo());
        List<AmsAsset> roomAssets = assets.findByTenantIdAndRoomId(actor.tenantId(), session.getRoomId());
        boolean elsewhere = serial != null && assets.findByTenantIdAndSerialIgnoreCase(actor.tenantId(), serial)
                .filter(a -> roomAssets.stream().noneMatch(r -> r.getId().equals(a.getId()))).isPresent();
        CaptureMatcher.Outcome outcome = CaptureMatcher.match(serial, uuid, seat, roomAssets, elsewhere);

        AmsCaptureRow row = rows.findByTenantIdAndSessionIdAndHostName(actor.tenantId(), sessionId, host)
                .orElseGet(AmsCaptureRow::new);
        row.setTenantId(actor.tenantId());
        row.setSessionId(sessionId);
        row.setHostName(host);
        row.setSerial(serial);
        row.setBoardUuid(uuid);
        row.setModel(AssetService.blankToNull(AssetService.limit(input.model(), 255, "Model")));
        row.setSeatNo(seat);
        row.setAssetId(outcome.asset() == null ? null : outcome.asset().getId());
        row.setResult(outcome.result().wire());
        rows.save(row);
        if (outcome.fill()) {
            AmsAsset asset = outcome.asset();
            asset.setSerial(serial);
            if (asset.getBoardUuid() == null) asset.setBoardUuid(uuid);
            assets.save(asset);
            recorder.record(actor, asset, EventKind.EDITED, "Bổ sung serial " + serial + " từ quét phòng máy", session.getCode());
        }
        return view(actor, session);
    }

    @Transactional(readOnly = true)
    public CaptureSession get(Actor actor, String id) {
        return view(actor, find(actor, id));
    }

    private CaptureSession view(Actor actor, AmsCaptureSession session) {
        String roomName = rooms.findByIdAndTenantId(session.getRoomId(), actor.tenantId()).map(AmsRoom::getName).orElse("");
        String schoolName = schools.findById(session.getSchoolId()).map(s -> s.getName()).orElse("");
        List<AmsAsset> roomAssets = assets.findByTenantIdAndRoomId(actor.tenantId(), session.getRoomId());
        List<CaptureRow> out = new ArrayList<>();
        Set<String> reported = new HashSet<>();
        for (AmsCaptureRow r : rows.findByTenantIdAndSessionIdOrderByHostNameAsc(actor.tenantId(), session.getId())) {
            AmsAsset asset = r.getAssetId() == null ? null : roomAssets.stream()
                    .filter(a -> a.getId().equals(r.getAssetId())).findFirst().orElse(null);
            if (asset != null) reported.add(asset.getId());
            out.add(new CaptureRow(r.getHostName(), r.getSerial(), r.getBoardUuid(), r.getModel(),
                    asset == null ? null : asset.getCode(), r.getSeatNo(), r.getResult()));
        }
        // Booked machines nobody reported yet.
        roomAssets.stream().filter(a -> !reported.contains(a.getId()))
                .sorted(java.util.Comparator.comparing(a -> a.getSeatNo() == null ? Integer.MAX_VALUE : a.getSeatNo()))
                .forEach(a -> out.add(new CaptureRow(null, null, null, null, a.getCode(), a.getSeatNo(),
                        CaptureResult.PENDING.wire())));
        return new CaptureSession(session.getId(), session.getCode(), schoolName, roomName, session.getExpiresAt(), out);
    }

    private AmsCaptureSession find(Actor actor, String id) {
        return sessions.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_CAPTURE_NOT_FOUND", "Không tìm thấy phiên quét"));
    }

    /** "Phòng máy 1" becomes PM1. */
    static String initials(String roomName) {
        String ascii = Normalizer.normalize(roomName == null ? "" : roomName, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('đ', 'd').replace('Đ', 'D').toUpperCase(Locale.ROOT);
        StringBuilder out = new StringBuilder();
        for (String word : ascii.split("[^A-Z0-9]+")) {
            if (!word.isEmpty() && out.length() < 4) out.append(word.charAt(0));
        }
        return out.isEmpty() ? "PM" : out.toString();
    }

    private static String randomSuffix() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 4; i++) out.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return out.toString();
    }
}
