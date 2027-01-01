package com.erg.ergspringboot.auth.internal.session;

import com.erg.ergspringboot.audit.AuditOutcome;
import com.erg.ergspringboot.audit.AuditOperations;
import com.erg.ergspringboot.audit.AuditRecord;
import com.erg.ergspringboot.auth.AuthOperations;
import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.common.response.ApiResponse;
import com.erg.ergspringboot.common.response.auth.AuthResponses.AuthResponse;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.platform.security.AuthorizationCapabilityPolicy;
import com.erg.ergspringboot.platform.security.EnteredSession;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.SecurityUtils;
import com.erg.ergspringboot.platform.security.TrustedClientIpResolver;
import com.erg.ergspringboot.platform.web.RequestCorrelation;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Vào hộ tài khoản": a system administrator (the platform-wide principal, nobody else) gets a session inside another
 * account of the same tenant and sees and does what that account does. The start and the end are audited by name, and
 * every write in between carries the administrator (added where audit rows are captured). Inside such a session the
 * account's password and recovery email cannot be changed (see {@link EnteredSessionLimits}), and nobody enters a
 * further account from it.
 */
@RestController
@RequestMapping("/api/v1/iam/impersonation")
public class AccountEntryController {

    static final String DENIED = "Chỉ Admin hệ thống mới vào hộ tài khoản khác được";
    private static final int REASON_MAX = 500;

    public record EnterRequest(String reason) {
    }

    /** {@code entered} is false for an ordinary session, and then the other two are null. */
    public record EntryState(boolean entered, String byUserId, String byName) {
    }

    private final AuthOperations auth;
    private final UserRepository users;
    private final AuditOperations audit;
    private final TrustedClientIpResolver clientIps;
    private final AuthorizationCapabilityPolicy policy = new AuthorizationCapabilityPolicy();

    public AccountEntryController(AuthOperations auth, UserRepository users, AuditOperations audit,
            TrustedClientIpResolver clientIps) {
        this.auth = auth;
        this.users = users;
        this.audit = audit;
        this.clientIps = clientIps;
    }

    @PostMapping("/{userId}")
    public ApiResponse<AuthResponse> enter(@PathVariable String userId, @RequestBody(required = false) EnterRequest body,
            HttpServletRequest request) {
        ErgPrincipal admin = SecurityUtils.requirePrincipal();
        if (!policy.isPlatformWide(admin) || EnteredSession.by(admin) != null) {
            throw new ForbiddenException(DENIED);
        }
        String reason = body == null || body.reason() == null ? "" : body.reason().trim();
        if (reason.isEmpty() || reason.length() > REASON_MAX) {
            throw new BadRequestException("Cần ghi lý do vào hộ, tối đa " + REASON_MAX + " ký tự");
        }
        if (admin.userId().equals(userId)) {
            throw new BadRequestException("Không vào hộ chính tài khoản của mình");
        }
        User target = users.findByIdAndTenantId(userId, admin.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("user not found"));
        if (!"ACTIVE".equalsIgnoreCase(target.getStatus())) {
            throw new BadRequestException("Tài khoản này đang bị khoá nên không vào hộ được");
        }
        String adminName = users.findByIdAndTenantId(admin.userId(), admin.tenantId()).map(User::getFullName).orElse("");
        AuthResponse data = auth.enteredSession(target.getId(), new AuthClientContext(clientIps.resolve(request),
                request.getHeader("User-Agent"), EnteredSession.DEVICE_PREFIX + admin.userId(), adminName, null));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("principalName", target.getFullName());
        details.put("administratorName", adminName);
        details.put("reason", reason);
        audit.capture(row(admin, "ACCESS_ACCOUNT_ENTERED", target.getId(), RequestCorrelation.current(request), details));
        return ApiResponse.success(200, "Entered account", data, request.getRequestURI(), RequestCorrelation.current(request));
    }

    /** Whether the caller's own session is an administrator inside this account; any signed-in session may ask. */
    @GetMapping
    public ApiResponse<EntryState> state(HttpServletRequest request) {
        ErgPrincipal principal = SecurityUtils.requirePrincipal();
        String by = EnteredSession.by(principal);
        return ApiResponse.success(200, "Entry state", new EntryState(by != null, by, EnteredSession.byName(principal)),
                request.getRequestURI(), RequestCorrelation.current(request));
    }

    /** Ends the entered session; the administrator's own session was never touched. */
    @PostMapping("/stop")
    public ApiResponse<EntryState> stop(HttpServletRequest request) {
        ErgPrincipal principal = SecurityUtils.requirePrincipal();
        if (EnteredSession.by(principal) == null) {
            throw new BadRequestException("Phiên này không phải phiên vào hộ");
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("enteredBy", EnteredSession.by(principal));
        details.put("enteredByName", EnteredSession.byName(principal));
        audit.capture(row(principal, "ACCESS_ACCOUNT_LEFT", principal.userId(), RequestCorrelation.current(request), details));
        auth.logout(principal.userId(), principal.tenantId(), principal.sessionId());
        return ApiResponse.success(200, "Left account", new EntryState(false, null, null), request.getRequestURI(),
                RequestCorrelation.current(request));
    }

    private static AuditRecord row(ErgPrincipal actor, String action, String userId, String requestId, Map<String, Object> details) {
        String tenant = SecurityUtils.normalizeTenant(actor.tenantId());
        return new AuditRecord(tenant, actor.userId(), "TENANT", tenant, action, "USER", userId, AuditOutcome.SUCCESS,
                requestId, requestId, null, details, null, OffsetDateTime.now(ZoneOffset.UTC), null);
    }
}
