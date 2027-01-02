package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.ActivityEntry;
import com.erg.ergspringboot.ams.AmsViews.ActivityPage;
import com.erg.ergspringboot.ams.AmsViews.RoleUser;
import com.erg.ergspringboot.ams.AmsViews.SheetLink;
import com.erg.ergspringboot.ams.AmsViews.SheetLinkInput;
import com.erg.ergspringboot.ams.persistence.AmsActivityRepository;
import com.erg.ergspringboot.ams.persistence.AmsSheetLink;
import com.erg.ergspringboot.ams.persistence.AmsSheetLinkRepository;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The AMS settings side: the activity log, who holds which AMS role, and the Google Sheet links. */
@Service
public class AdminService {

    static final int MAX_PAGE_SIZE = 200;
    private static final Map<String, String> ROLES = new LinkedHashMap<>();

    static {
        ROLES.put("system.super_admin", "admin");
        ROLES.put("ams_manager", "manager");
        ROLES.put("ams_staff", "it_staff");
    }

    private final AmsActivityRepository log;
    private final AmsSheetLinkRepository sheets;
    private final UserRepository users;
    private final ActivityLog activity;

    AdminService(AmsActivityRepository log, AmsSheetLinkRepository sheets, UserRepository users, ActivityLog activity) {
        this.log = log;
        this.sheets = sheets;
        this.users = users;
        this.activity = activity;
    }

    /** {@code from} and {@code to} are inclusive Vietnam dates (yyyy-MM-dd); {@code actor} matches a name fragment or a user id. */
    @Transactional(readOnly = true)
    public ActivityPage activity(Actor actor, Integer page, Integer size, String who, String from, String to) {
        int p = Math.max(page == null ? 0 : page, 0);
        int s = Math.min(Math.max(size == null ? 25 : size, 1), MAX_PAGE_SIZE);
        OffsetDateTime start = day(from, LocalDate.of(2000, 1, 1)).atStartOfDay(AssetMapper.VIETNAM).toOffsetDateTime();
        OffsetDateTime end = day(to, LocalDate.of(2099, 12, 31)).plusDays(1).atStartOfDay(AssetMapper.VIETNAM).toOffsetDateTime();
        String needle = who == null ? "" : who.trim();
        var result = log.search(actor.tenantId(), needle.toLowerCase(Locale.ROOT), needle, start, end, PageRequest.of(p, s));
        return new ActivityPage(result.getContent().stream().map(a -> new ActivityEntry(a.getId(), a.getAt(), a.getActorId(),
                a.getActorName(), a.getAction(), a.getTargetType(), a.getTargetId(), a.getSummary())).toList(),
                result.getTotalElements());
    }

    /** Highest role wins when a user holds several. */
    @Transactional(readOnly = true)
    public List<RoleUser> roleUsers(Actor actor) {
        Map<String, String> roleOf = new LinkedHashMap<>();
        ROLES.forEach((roleName, wire) -> users.findActiveUserIdsHoldingRole(actor.tenantId(), roleName)
                .forEach(id -> roleOf.putIfAbsent(id, wire)));
        if (roleOf.isEmpty()) return List.of();
        List<RoleUser> out = new ArrayList<>();
        for (User u : users.findAllById(roleOf.keySet())) {
            if (!actor.tenantId().equals(u.getTenantId())) continue;
            out.add(new RoleUser(u.getId(), u.getFullName() == null ? u.getEmail() : u.getFullName(), u.getEmail(),
                    roleOf.get(u.getId()), List.of()));
        }
        out.sort(Comparator.comparing(RoleUser::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    @Transactional(readOnly = true)
    public List<SheetLink> sheetLinks(Actor actor) {
        return sheets.findByTenantIdOrderByTitleAsc(actor.tenantId()).stream().map(AdminService::view).toList();
    }

    @Transactional
    public SheetLink addSheetLink(Actor actor, SheetLinkInput in) {
        requireSheets(actor);
        if (in == null || in.title() == null || in.title().isBlank() || in.url() == null) {
            throw AmsException.invalid("Cần tiêu đề và đường dẫn Google Sheet");
        }
        String url = in.url().trim();
        if (!url.startsWith("https://docs.google.com/spreadsheets/") || url.length() > 512) {
            throw AmsException.invalid("Đường dẫn phải là Google Sheet (https://docs.google.com/spreadsheets/...)");
        }
        AmsSheetLink link = new AmsSheetLink();
        link.setTenantId(actor.tenantId());
        link.setTitle(AssetService.limit(in.title(), 255, "Tiêu đề"));
        link.setUrl(url);
        link.setTabs(in.tabs() == null ? "" : in.tabs().stream().map(String::trim).filter(t -> !t.isEmpty())
                .collect(Collectors.joining("\n")));
        link.setSchedule(in.schedule() == null ? "" : AssetService.limit(in.schedule(), 64, "Lịch chạy"));
        sheets.save(link);
        activity.record(actor, "sheet.add", "sheet_link", link.getId(), "Thêm liên kết Sheet " + link.getTitle());
        return view(link);
    }

    @Transactional
    public void deleteSheetLink(Actor actor, String id) {
        requireSheets(actor);
        AmsSheetLink link = sheets.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_SHEET_LINK_NOT_FOUND", "Không tìm thấy liên kết Sheet"));
        sheets.delete(link);
        activity.record(actor, "sheet.delete", "sheet_link", id, "Xoá liên kết Sheet " + link.getTitle());
    }

    private static void requireSheets(Actor actor) {
        if (!actor.rights().sheets()) {
            throw new AmsException(HttpStatus.FORBIDDEN, "AMS_EXPORT_REQUIRED", "Cần quyền xuất khấu hao để sửa liên kết Sheet");
        }
    }

    private static SheetLink view(AmsSheetLink l) {
        List<String> tabs = l.getTabs().isBlank() ? List.of() : List.of(l.getTabs().split("\n"));
        return new SheetLink(l.getId(), l.getTitle(), l.getUrl(), tabs, l.getLastRunAt(), l.getLastStatus(), l.getSchedule());
    }

    private static LocalDate day(String value, LocalDate fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException bad) {
            throw AmsException.invalid("Ngày phải có dạng yyyy-MM-dd");
        }
    }
}
