package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.exception.BadRequestException;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The colour scheme a student picked (V233, BUG-055), kept on the account so it follows them to another device. */
@Service
public class StudentThemeService {

    /** The 8 approved schemes of the web app's erg-color-schemes.ts, plus "system" (follow the device's light/dark). */
    static final Set<String> THEMES = Set.of("light", "sepia", "mint", "dim", "warm", "night", "forest", "plum", "system");
    static final String DEFAULT = "light";

    private final NamedParameterJdbcTemplate jdbc;

    public StudentThemeService(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Transactional(readOnly = true)
    public String myTheme(String tenantId, String userId) {
        List<String> rows = jdbc.queryForList("select theme from student_theme where tenant_id = :t and user_id = :u",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId), String.class);
        return rows.isEmpty() || !THEMES.contains(rows.get(0)) ? DEFAULT : rows.get(0);
    }

    @Transactional
    public String setTheme(String tenantId, String userId, String theme) {
        if (theme == null || !THEMES.contains(theme)) {
            throw new BadRequestException("Unknown theme: " + theme);
        }
        jdbc.update("""
                insert into student_theme (tenant_id, user_id, theme, updated_at) values (:t, :u, :theme, now())
                on conflict (tenant_id, user_id) do update set theme = excluded.theme, updated_at = now()
                """, new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("theme", theme));
        return theme;
    }
}
