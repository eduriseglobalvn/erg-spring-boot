package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.Onboard;
import com.erg.ergspringboot.ams.AmsViews.OnboardResult;
import com.erg.ergspringboot.ams.AmsViews.OnboardRow;
import com.erg.ergspringboot.ams.AssetOwnership;
import com.erg.ergspringboot.ams.AssetStatus;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.LabelState;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsRoom;
import com.erg.ergspringboot.ams.persistence.AmsRoomRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Books the machines a school already runs into the asset book (they were never bought through a lot): deployed at
 * the school, in the room and seat given, accepted on the handover date. Rows with a serial that is already booked
 * at the same school are skipped, so sending the same sheet twice creates nothing new.
 */
@Service
public class OnboardService {

    static final int MAX_ROWS = 500;

    private final AmsAssetRepository assets;
    private final AmsCategoryRepository categories;
    private final AmsRoomRepository rooms;
    private final EducationUnitRepository schools;
    private final CodeGenerator codes;
    private final EventRecorder recorder;
    private final ActivityLog activity;

    OnboardService(AmsAssetRepository assets, AmsCategoryRepository categories, AmsRoomRepository rooms,
            EducationUnitRepository schools, CodeGenerator codes, EventRecorder recorder, ActivityLog activity) {
        this.assets = assets;
        this.categories = categories;
        this.rooms = rooms;
        this.schools = schools;
        this.codes = codes;
        this.recorder = recorder;
        this.activity = activity;
    }

    @Transactional
    public OnboardResult onboard(Actor actor, Onboard c) {
        if (c == null || c.schoolId() == null || c.handoverDate() == null || c.rows() == null || c.rows().isEmpty()) {
            throw AmsException.invalid("Cần trường, ngày bàn giao và ít nhất một dòng");
        }
        if (c.rows().size() > MAX_ROWS) throw AmsException.invalid("Tối đa " + MAX_ROWS + " dòng mỗi lần");
        EducationUnit school = schools.findByIdAndTenantId(c.schoolId(), actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_SCHOOL_NOT_FOUND", "Không tìm thấy trường"));
        AmsRoom room = resolveRoom(actor, school, c.roomId());
        Map<String, AmsCategory> cats = categories.findByTenantIdOrderByCodeAsc(actor.tenantId()).stream()
                .collect(Collectors.toMap(AmsCategory::getId, Function.identity()));
        Set<Integer> seatsInSheet = new HashSet<>();
        Set<String> serialsInSheet = new HashSet<>();
        Set<Integer> seatsBooked = room == null ? Set.of() : assets.findByTenantIdAndRoomId(actor.tenantId(), room.getId())
                .stream().map(AmsAsset::getSeatNo).filter(java.util.Objects::nonNull).collect(Collectors.toSet());

        List<OnboardRow> fresh = new ArrayList<>();
        int skipped = 0;
        for (OnboardRow row : c.rows()) {
            validate(actor, row, cats, room);
            String serial = AssetService.blankToNull(row.serial());
            if (serial != null && !serialsInSheet.add(serial.toLowerCase(java.util.Locale.ROOT))) {
                throw AmsException.conflict("AMS_SERIAL_DUPLICATE", "Serial " + serial + " xuất hiện hai lần trong bảng");
            }
            if (serial != null) {
                Optional<AmsAsset> booked = assets.findByTenantIdAndSerialIgnoreCase(actor.tenantId(), serial);
                if (booked.isPresent()) {
                    if (school.getId().equals(booked.get().getSchoolId())) {
                        skipped++;
                        continue;
                    }
                    throw AmsException.conflict("AMS_SERIAL_DUPLICATE", "Serial " + serial + " đã gắn với tài sản "
                            + booked.get().getCode());
                }
            }
            if (row.seatNo() != null && (!seatsInSheet.add(row.seatNo()) || seatsBooked.contains(row.seatNo()))) {
                throw AmsException.conflict("AMS_SEAT_TAKEN", "Chỗ ngồi " + row.seatNo() + " đã có máy");
            }
            fresh.add(row);
        }

        List<AmsAsset> created = new ArrayList<>();
        Map<String, List<OnboardRow>> byCategory = fresh.stream().collect(Collectors.groupingBy(OnboardRow::categoryId));
        for (var entry : byCategory.entrySet()) {
            List<String> assetCodes = codes.assetCodes(actor.tenantId(), cats.get(entry.getKey()).getCode(), entry.getValue().size());
            for (int i = 0; i < entry.getValue().size(); i++) {
                created.add(newAsset(actor, school, room, c, entry.getValue().get(i), assetCodes.get(i)));
            }
        }
        assets.saveAll(created);
        recorder.recordAll(actor, created, EventKind.CREATED, "Ghi sổ khi tiếp nhận tại " + school.getName(), null);
        activity.record(actor, "asset.onboard", "school", school.getId(), "Ghi sổ " + created.size() + " máy tại " + school.getName());
        return new OnboardResult(created.size(), skipped);
    }

    private void validate(Actor actor, OnboardRow row, Map<String, AmsCategory> cats, AmsRoom room) {
        if (row == null || row.model() == null || row.model().isBlank() || row.model().trim().length() > 255
                || row.categoryId() == null || !cats.containsKey(row.categoryId())) {
            throw AmsException.invalid("Mỗi dòng cần model và loại thiết bị hợp lệ");
        }
        if (row.serial() != null && row.serial().trim().length() > 128) throw AmsException.invalid("Serial tối đa 128 ký tự");
        if (row.cost() != null) {
            AssetService.requireFinance(actor);
            if (row.cost() < 0) throw AmsException.invalid("Giá trị không được âm");
        }
        checkSeatInRoom(room, row.seatNo());
    }

    /** Shared with the blank-label flow: the room must belong to the school (no room is allowed). */
    AmsRoom resolveRoom(Actor actor, EducationUnit school, String roomId) {
        if (roomId == null) return null;
        return rooms.findByIdAndTenantId(roomId, actor.tenantId())
                .filter(r -> r.getSchoolId().equals(school.getId()))
                .orElseThrow(() -> AmsException.invalid("Phòng máy không thuộc trường đã chọn"));
    }

    static void checkSeatInRoom(AmsRoom room, Integer seatNo) {
        if (seatNo == null) return;
        if (room == null) throw AmsException.invalid("Có chỗ ngồi thì cần chọn phòng máy");
        int lastSeat = room.getSeatCount() > 0 ? room.getSeatCount() : SiteService.MAX_SEATS;
        if (seatNo < 1 || seatNo > lastSeat) throw AmsException.invalid("Chỗ ngồi " + seatNo + " nằm ngoài phòng máy");
    }

    private AmsAsset newAsset(Actor actor, EducationUnit school, AmsRoom room, Onboard c, OnboardRow row, String code) {
        AmsAsset asset = new AmsAsset();
        asset.setTenantId(actor.tenantId());
        asset.setCode(code);
        asset.setQrToken(QrTokens.next());
        asset.setCategoryId(row.categoryId());
        asset.setModel(row.model().trim());
        asset.setSerial(AssetService.blankToNull(row.serial()));
        asset.setStatus(AssetStatus.DEPLOYED.wire());
        asset.setOwnership(AssetOwnership.UNASSIGNED.wire());
        asset.setSchoolId(school.getId());
        asset.setRoomId(room == null ? null : room.getId());
        asset.setSeatNo(row.seatNo());
        asset.setAcceptanceDate(c.handoverDate());
        asset.setCost(row.cost());
        asset.setLabelState(LabelState.NONE.wire());
        asset.setCreatedBy(actor.userId());
        return asset;
    }
}
