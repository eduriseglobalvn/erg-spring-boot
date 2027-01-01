package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.Room;
import com.erg.ergspringboot.ams.AmsViews.RoomInput;
import com.erg.ergspringboot.ams.AmsViews.School;
import com.erg.ergspringboot.ams.AmsViews.Seat;
import com.erg.ergspringboot.ams.LabelState;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsCaptureSessionRepository;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsContract;
import com.erg.ergspringboot.ams.persistence.AmsContractRepository;
import com.erg.ergspringboot.ams.persistence.AmsIncident;
import com.erg.ergspringboot.ams.persistence.AmsIncidentRepository;
import com.erg.ergspringboot.ams.persistence.AmsRoom;
import com.erg.ergspringboot.ams.persistence.AmsRoomRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Schools (owned by the organization module, read here with their asset figures) and the machine rooms AMS keeps
 * for them. A school is a unit of type school; AMS never creates or renames one.
 */
@Service
public class SiteService {

    static final int MAX_SEATS = 500;
    static final int MAX_GRID = 50;
    private static final String RESOLVED = "resolved";

    private final EducationUnitRepository schools;
    private final AmsRoomRepository rooms;
    private final AmsAssetRepository assets;
    private final AmsCategoryRepository categories;
    private final AmsContractRepository contracts;
    private final AmsIncidentRepository incidents;
    private final AmsCaptureSessionRepository captures;
    private final ActivityLog activity;
    private final Clock clock;

    SiteService(EducationUnitRepository schools, AmsRoomRepository rooms, AmsAssetRepository assets,
            AmsCategoryRepository categories, AmsContractRepository contracts, AmsIncidentRepository incidents,
            AmsCaptureSessionRepository captures, ActivityLog activity, Clock clock) {
        this.schools = schools;
        this.rooms = rooms;
        this.assets = assets;
        this.categories = categories;
        this.contracts = contracts;
        this.incidents = incidents;
        this.captures = captures;
        this.activity = activity;
        this.clock = clock;
    }

    /** One pass over the tenant's placed assets (a few thousand rows): counts, book value, label progress, incidents. */
    @Transactional(readOnly = true)
    public List<School> schools(Actor actor) {
        String tenant = actor.tenantId();
        // A lost machine keeps its school in the book but is no longer one of the school's machines.
        Map<String, List<AmsAsset>> bySchool = assets.findByTenantIdAndSchoolIdIsNotNull(tenant).stream()
                .filter(a -> !Books.gone(a.getStatus())).collect(Collectors.groupingBy(AmsAsset::getSchoolId));
        LocalDate today = LocalDate.now(clock.withZone(AssetMapper.VIETNAM));
        Map<String, Long> fees = new HashMap<>();
        for (AmsContract c : contracts.findByTenantIdOrderByStartDateDescCodeDesc(tenant)) {
            if (c.getMonthlyFee() != null && InvestmentService.running(c, today)) {
                fees.merge(c.getSchoolId(), c.getMonthlyFee(), Long::sum);
            }
        }
        Map<String, AmsCategory> cats = categories.findByTenantIdOrderByCodeAsc(tenant).stream()
                .collect(Collectors.toMap(AmsCategory::getId, Function.identity()));
        Map<String, Long> roomCounts = rooms.findByTenantIdOrderByNameAsc(tenant).stream()
                .collect(Collectors.groupingBy(AmsRoom::getSchoolId, Collectors.counting()));
        Map<String, Long> contractCounts = contracts.findByTenantIdOrderByStartDateDescCodeDesc(tenant).stream()
                .collect(Collectors.groupingBy(AmsContract::getSchoolId, Collectors.counting()));
        Map<String, String> schoolOfAsset = new HashMap<>();
        bySchool.forEach((school, list) -> list.forEach(a -> schoolOfAsset.put(a.getId(), school)));
        Map<String, Long> openIncidents = incidents.findByTenantIdAndStatusNot(tenant, RESOLVED).stream()
                .map(i -> schoolOfAsset.get(i.getAssetId())).filter(Objects::nonNull)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        YearMonth now = YearMonth.now(clock.withZone(AssetMapper.VIETNAM));
        return schools.findByTenantIdOrderByNameAsc(tenant).stream().filter(SiteService::isSchool).map(u -> {
            List<AmsAsset> own = bySchool.getOrDefault(u.getId(), List.of());
            Long book = null;
            Long cost = null;
            if (actor.totals()) {
                book = 0L;
                cost = 0L;
                for (AmsAsset a : own) {
                    if (a.getCost() == null || !Books.owned(a)) continue;
                    book += Books.bookValue(a, cats.get(a.getCategoryId()), now);
                    cost += a.getCost();
                }
            }
            return new School(u.getId(), u.getName(), "", roomCounts.getOrDefault(u.getId(), 0L).intValue(), own.size(),
                    book, contractCounts.getOrDefault(u.getId(), 0L).intValue(),
                    openIncidents.getOrDefault(u.getId(), 0L), onboardState(own), cost,
                    actor.costRead() ? fees.getOrDefault(u.getId(), 0L) : null);
        }).toList();
    }

    @Transactional(readOnly = true)
    public School school(Actor actor, String id) {
        return schools(actor).stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow(SiteService::schoolNotFound);
    }

    /** not_started: nothing booked; reconciled: every label paired; labelling: some labels printed or paired; else in_book. */
    static String onboardState(List<AmsAsset> own) {
        if (own.isEmpty()) return "not_started";
        long paired = own.stream().filter(a -> LabelState.PAIRED.wire().equals(a.getLabelState())).count();
        if (paired == own.size()) return "reconciled";
        boolean anyLabel = own.stream().anyMatch(a -> !LabelState.NONE.wire().equals(a.getLabelState()));
        return anyLabel ? "labelling" : "in_book";
    }

    @Transactional(readOnly = true)
    public List<Room> rooms(Actor actor, String schoolId) {
        requireSchool(actor, schoolId);
        return views(actor, rooms.findByTenantIdAndSchoolIdOrderByNameAsc(actor.tenantId(), schoolId));
    }

    @Transactional(readOnly = true)
    public Room room(Actor actor, String id) {
        return views(actor, List.of(find(actor, id))).get(0);
    }

    @Transactional
    public Room createRoom(Actor actor, String schoolId, RoomInput input) {
        EducationUnit school = requireSchool(actor, schoolId);
        if (input == null || input.name() == null || input.name().isBlank()) throw AmsException.invalid("Cần tên phòng máy");
        String name = AssetService.limit(input.name(), 255, "Tên phòng");
        if (rooms.existsByTenantIdAndSchoolIdAndNameIgnoreCase(actor.tenantId(), schoolId, name)) {
            throw AmsException.conflict("AMS_ROOM_DUPLICATE", "Trường đã có phòng máy tên này");
        }
        AmsRoom room = new AmsRoom();
        room.setTenantId(actor.tenantId());
        room.setSchoolId(schoolId);
        room.setName(name);
        apply(room, input);
        rooms.save(room);
        activity.record(actor, "room.create", "room", room.getId(), "Thêm " + name + " cho " + school.getName());
        return views(actor, List.of(room)).get(0);
    }

    @Transactional
    public Room patchRoom(Actor actor, String id, RoomInput input) {
        AmsRoom room = find(actor, id);
        if (input.name() != null) {
            if (input.name().isBlank()) throw AmsException.invalid("Tên phòng không được để trống");
            String name = AssetService.limit(input.name(), 255, "Tên phòng");
            if (!name.equalsIgnoreCase(room.getName()) && rooms.existsByTenantIdAndSchoolIdAndNameIgnoreCase(
                    actor.tenantId(), room.getSchoolId(), name)) {
                throw AmsException.conflict("AMS_ROOM_DUPLICATE", "Trường đã có phòng máy tên này");
            }
            room.setName(name);
        }
        apply(room, input);
        int highestSeat = assets.findByTenantIdAndRoomIdIn(actor.tenantId(), List.of(id)).stream()
                .map(AmsAsset::getSeatNo).filter(Objects::nonNull).mapToInt(Integer::intValue).max().orElse(0);
        if (room.getSeatCount() > 0 && highestSeat > room.getSeatCount()) {
            throw AmsException.conflict("AMS_SEAT_TAKEN", "Chỗ ngồi " + highestSeat + " đang có máy, không thể thu nhỏ phòng");
        }
        rooms.save(room);
        activity.record(actor, "room.update", "room", id, "Sửa " + room.getName());
        return views(actor, List.of(room)).get(0);
    }

    @Transactional
    public void deleteRoom(Actor actor, String id) {
        AmsRoom room = find(actor, id);
        if (assets.existsByTenantIdAndRoomId(actor.tenantId(), id) || captures.existsByTenantIdAndRoomId(actor.tenantId(), id)) {
            throw AmsException.conflict("AMS_ROOM_IN_USE", "Phòng máy còn tài sản hoặc phiên quét, không thể xoá");
        }
        rooms.delete(room);
        activity.record(actor, "room.delete", "room", id, "Xoá " + room.getName());
    }

    private static void apply(AmsRoom room, RoomInput input) {
        if (input.seatCount() != null) room.setSeatCount(bounded(input.seatCount(), MAX_SEATS, "Số chỗ"));
        if (input.rows() != null) room.setGridRows(bounded(input.rows(), MAX_GRID, "Số hàng"));
        if (input.cols() != null) room.setGridCols(bounded(input.cols(), MAX_GRID, "Số cột"));
        if (room.getGridRows() > 0 && room.getGridCols() > 0 && room.getGridRows() * room.getGridCols() < room.getSeatCount()) {
            throw AmsException.invalid("Lưới hàng x cột không đủ chỗ cho số chỗ ngồi");
        }
    }

    private static int bounded(int value, int max, String what) {
        if (value < 0 || value > max) throw AmsException.invalid(what + " từ 0 đến " + max);
        return value;
    }

    private List<Room> views(Actor actor, List<AmsRoom> list) {
        if (list.isEmpty()) return List.of();
        List<String> ids = list.stream().map(AmsRoom::getId).toList();
        Map<String, List<AmsAsset>> byRoom = assets.findByTenantIdAndRoomIdIn(actor.tenantId(), ids).stream()
                .collect(Collectors.groupingBy(AmsAsset::getRoomId));
        Set<String> withOpenIncident = incidents.findByTenantIdAndStatusNot(actor.tenantId(), RESOLVED).stream()
                .map(AmsIncident::getAssetId).collect(Collectors.toSet());
        return list.stream().map(r -> {
            Map<Integer, List<AmsAsset>> bySeat = byRoom.getOrDefault(r.getId(), List.of()).stream()
                    .filter(a -> a.getSeatNo() != null).collect(Collectors.groupingBy(AmsAsset::getSeatNo));
            int last = Math.max(r.getSeatCount(), bySeat.keySet().stream().mapToInt(Integer::intValue).max().orElse(0));
            List<Seat> seats = new ArrayList<>(last);
            for (int n = 1; n <= last; n++) {
                List<AmsAsset> here = bySeat.getOrDefault(n, List.of());
                seats.add(new Seat(n, here.stream().map(AmsAsset::getId).toList(), seatState(here, withOpenIncident)));
            }
            return new Room(r.getId(), r.getSchoolId(), r.getName(), r.getSeatCount(), r.getGridRows(), r.getGridCols(), seats);
        }).toList();
    }

    private static String seatState(List<AmsAsset> here, Set<String> withOpenIncident) {
        if (here.isEmpty()) return "empty";
        if (here.stream().anyMatch(a -> "in_repair".equals(a.getStatus()) || "lost".equals(a.getStatus())
                || withOpenIncident.contains(a.getId()))) {
            return "error";
        }
        boolean loose = here.stream().anyMatch(a -> !LabelState.PAIRED.wire().equals(a.getLabelState()) || a.getSerial() == null);
        return loose ? "warn" : "ok";
    }

    private AmsRoom find(Actor actor, String id) {
        return rooms.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_ROOM_NOT_FOUND", "Không tìm thấy phòng máy"));
    }

    private EducationUnit requireSchool(Actor actor, String id) {
        return schools.findByIdAndTenantId(id, actor.tenantId()).filter(SiteService::isSchool)
                .orElseThrow(SiteService::schoolNotFound);
    }

    private static boolean isSchool(EducationUnit u) {
        return "school".equalsIgnoreCase(u.getType());
    }

    private static AmsException schoolNotFound() {
        return AmsException.notFound("AMS_SCHOOL_NOT_FOUND", "Không tìm thấy trường");
    }
}
