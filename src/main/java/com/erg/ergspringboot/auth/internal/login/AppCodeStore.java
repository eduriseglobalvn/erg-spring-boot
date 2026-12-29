package com.erg.ergspringboot.auth.internal.login;

import com.erg.ergspringboot.auth.AuthTokenService;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** One-time codes that let the desktop app take over the sign-in of the web page that opened it. */
@Component
public class AppCodeStore {
    public static final int TTL_SECONDS = 60;

    private final JdbcTemplate jdbc;
    private final AuthTokenService tokens;

    public AppCodeStore(JdbcTemplate jdbc, AuthTokenService tokens) {
        this.jdbc = jdbc;
        this.tokens = tokens;
    }

    /** The newest code replaces the user's earlier ones, so a link that was never opened leaves nothing behind. */
    String issue(String tenantId, String userId) {
        jdbc.update("delete from auth_app_codes where tenant_id = ? and user_id = ?", tenantId, userId);
        String code = tokens.newToken();
        jdbc.update("insert into auth_app_codes (code_hash, tenant_id, user_id, expires_at) values (?, ?, ?, now() + make_interval(secs => ?))",
                tokens.hashToken(code), tenantId, userId, TTL_SECONDS);
        return code;
    }

    /** The user the code was made for; deleting it in the same statement makes it work once, also for two calls at a time. */
    Optional<String> redeem(String code) {
        return jdbc.query("delete from auth_app_codes where code_hash = ? returning case when expires_at > now() then user_id end",
                (row, n) -> Optional.ofNullable(row.getString(1)), tokens.hashToken(code)).stream().findFirst().flatMap(user -> user);
    }
}
