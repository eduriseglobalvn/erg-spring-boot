package com.erg.ergspringboot.lms.internal.practice;

import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.range;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.text;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.internal.practice.AppThemeDtos.AppThemeDetail;
import com.erg.ergspringboot.lms.internal.practice.AppThemeDtos.CurrentAppTheme;
import com.erg.ergspringboot.lms.internal.practice.AppThemeDtos.AppTheme;
import com.erg.ergspringboot.lms.internal.practice.AppThemeDtos.AppThemeRequest;
import com.erg.ergspringboot.utils.IdGenerator;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Holiday looks of the ERG Practice desktop app: which one is on today, and their upkeep. The rows are global data
 * ({@code app_holiday_themes} has no tenant), because the app asks before anybody has signed in.
 */
@Service
@Transactional("postgresTransactionManager")
public class AppThemeService {

    static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    static final Set<String> MOTIFS = Set.of("blossom", "snow", "lantern", "star", "flower", "firework", "none");
    private static final Pattern CODE = Pattern.compile("^[A-Z0-9_]{2,64}$");
    private static final Pattern COLOR = Pattern.compile("^#[0-9A-Fa-f]{6}$");
    private static final String COLUMNS =
            "id, code, name, greeting, motif, color_1, color_2, color_3, start_date, end_date, repeat_yearly, enabled, priority";

    private final JdbcTemplate jdbc;

    public AppThemeService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code date} (yyyy-MM-dd) previews another day; without it, today in Vietnam. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public CurrentAppTheme current(String date) {
        LocalDate day = date == null || date.isBlank() ? LocalDate.now(VIETNAM) : date(date, "date");
        return new CurrentAppTheme(pick(list(), day));
    }

    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<AppThemeDetail> list() {
        return jdbc.query("select " + COLUMNS + " from app_holiday_themes order by priority desc, start_date, code",
                (rs, i) -> new AppThemeDetail(rs.getString("id"), rs.getString("code"), rs.getString("name"), rs.getString("greeting"),
                        rs.getString("motif"), List.of(rs.getString("color_1"), rs.getString("color_2"), rs.getString("color_3")),
                        rs.getDate("start_date").toLocalDate().toString(), rs.getDate("end_date").toLocalDate().toString(),
                        rs.getBoolean("repeat_yearly"), rs.getBoolean("enabled"), rs.getInt("priority")));
    }

    public AppThemeDetail create(AppThemeRequest body) {
        Object[] values = values(body);
        requireFreeCode((String) values[0], null);
        String id = IdGenerator.newId();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("""
                insert into app_holiday_themes (code, name, greeting, motif, color_1, color_2, color_3, start_date, end_date,
                    repeat_yearly, enabled, priority, id, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, with(values, id, now, now));
        return one(id);
    }

    /** Replaces the whole look. */
    public AppThemeDetail update(String id, AppThemeRequest body) {
        one(id);
        Object[] values = values(body);
        requireFreeCode((String) values[0], id);
        jdbc.update("""
                update app_holiday_themes set code = ?, name = ?, greeting = ?, motif = ?, color_1 = ?, color_2 = ?, color_3 = ?,
                    start_date = ?, end_date = ?, repeat_yearly = ?, enabled = ?, priority = ?, updated_at = ?
                where id = ?
                """, with(values, Timestamp.from(Instant.now()), id));
        return one(id);
    }

    public void delete(String id) {
        if (jdbc.update("delete from app_holiday_themes where id = ?", id) == 0) throw new ResourceNotFoundException("theme not found");
    }

    /**
     * The look that holds {@code day}: the highest priority wins, then a dated look over a yearly one (Tết over the solar
     * New Year), then the code. Disabled looks never match.
     */
    static AppTheme pick(List<AppThemeDetail> themes, LocalDate day) {
        return themes.stream()
                .filter(theme -> theme.enabled() && occurrence(theme, day) != null)
                .min(Comparator.comparingInt((AppThemeDetail theme) -> -theme.priority())
                        .thenComparing(AppThemeDetail::repeatYearly).thenComparing(AppThemeDetail::code))
                .map(theme -> {
                    LocalDate[] range = occurrence(theme, day);
                    return new AppTheme(theme.code(), theme.name(), theme.greeting(), theme.motif(), theme.colors(),
                            range[0].toString(), range[1].toString());
                }).orElse(null);
    }

    /**
     * The first and last day of the occurrence that holds {@code day}, or null. A yearly look compares month and day
     * only, and one whose end is earlier in the year than its start (28/12 to 03/01) wraps over New Year.
     */
    static LocalDate[] occurrence(AppThemeDetail theme, LocalDate day) {
        LocalDate start = LocalDate.parse(theme.startDate());
        LocalDate end = LocalDate.parse(theme.endDate());
        if (!theme.repeatYearly()) return day.isBefore(start) || day.isAfter(end) ? null : new LocalDate[] {start, end};
        MonthDay from = MonthDay.from(start);
        MonthDay to = MonthDay.from(end);
        MonthDay at = MonthDay.from(day);
        int year = day.getYear();
        if (!from.isAfter(to)) {
            return at.isBefore(from) || at.isAfter(to) ? null : new LocalDate[] {from.atYear(year), to.atYear(year)};
        }
        if (!at.isBefore(from)) return new LocalDate[] {from.atYear(year), to.atYear(year + 1)};
        return at.isAfter(to) ? null : new LocalDate[] {from.atYear(year - 1), to.atYear(year)};
    }

    private AppThemeDetail one(String id) {
        return list().stream().filter(theme -> theme.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("theme not found"));
    }

    private void requireFreeCode(String code, String exceptId) {
        if (list().stream().anyMatch(theme -> theme.code().equals(code) && !theme.id().equals(exceptId))) {
            throw new ConflictException("a theme with code " + code + " already exists");
        }
    }

    /** Validated column values in the order both statements bind them. */
    private static Object[] values(AppThemeRequest body) {
        if (body == null) throw new BadRequestException("body is required");
        String code = text(body.code(), "code", 64);
        if (!CODE.matcher(code).matches()) throw new BadRequestException("code must be 2 to 64 of A-Z, 0-9 and _");
        if (body.motif() == null || !MOTIFS.contains(body.motif())) {
            throw new BadRequestException("motif must be one of " + MOTIFS.stream().sorted().toList());
        }
        List<String> colors = body.colors() == null ? List.of() : body.colors();
        if (colors.size() != 3 || colors.stream().anyMatch(color -> color == null || !COLOR.matcher(color).matches())) {
            throw new BadRequestException("colors must be three #RRGGBB values");
        }
        LocalDate start = date(body.startDate(), "startDate");
        LocalDate end = date(body.endDate(), "endDate");
        boolean yearly = Boolean.TRUE.equals(body.repeatYearly());
        // A yearly look may end "before" it starts: it wraps over New Year.
        if (!yearly && end.isBefore(start)) throw new BadRequestException("endDate must not be before startDate");
        return new Object[] {code, text(body.name(), "name", 120), text(body.greeting(), "greeting", 200), body.motif(),
                colors.get(0).toUpperCase(Locale.ROOT), colors.get(1).toUpperCase(Locale.ROOT), colors.get(2).toUpperCase(Locale.ROOT),
                Date.valueOf(start), Date.valueOf(end), yearly, !Boolean.FALSE.equals(body.enabled()),
                body.priority() == null ? 0 : range(body.priority(), -1000, 1000, "priority")};
    }

    private static Object[] with(Object[] values, Object... more) {
        Object[] all = new Object[values.length + more.length];
        System.arraycopy(values, 0, all, 0, values.length);
        System.arraycopy(more, 0, all, values.length, more.length);
        return all;
    }

    private static LocalDate date(String value, String field) {
        try {
            return LocalDate.parse(text(value, field, 10));
        } catch (DateTimeParseException invalid) {
            throw new BadRequestException(field + " must be a date as yyyy-MM-dd");
        }
    }
}
