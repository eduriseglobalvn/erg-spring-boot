package com.erg.ergspringboot.auth;

import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.common.request.auth.AuthRequests.LoginRequest;
import com.erg.ergspringboot.common.request.auth.AuthRequests.RefreshRequest;
import com.erg.ergspringboot.common.response.auth.AuthResponses.AuthResponse;
import com.erg.ergspringboot.common.response.auth.AuthResponses.IpSecurityStatusResponse;
import com.erg.ergspringboot.common.response.auth.AuthResponses.LoginAttemptResponse;
import com.erg.ergspringboot.common.response.auth.AuthResponses.TokenResponse;
import com.erg.ergspringboot.common.request.users.UserRequests.RecoveryEmailChallengeRequest;
import com.erg.ergspringboot.common.response.users.UserResponses.RecoveryEmailChallengeResponse;
import com.erg.ergspringboot.common.response.users.UserResponses.RecoveryEmailVerificationResponse;
import com.erg.ergspringboot.auth.internal.login.AuthLoginUseCase;
import com.erg.ergspringboot.auth.internal.refresh.AuthRefreshUseCase;
import com.erg.ergspringboot.auth.internal.security.AuthSecurityQueryUseCase;
import com.erg.ergspringboot.auth.internal.session.AuthSessionLifecycleUseCase;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.util.List;
import org.springframework.stereotype.Service;

/** Public authentication facade for login, refresh and session lifecycle. */
@Service
public class AuthOperations {
    private final AuthLoginUseCase loginFlow;
    private final AuthRefreshUseCase refreshFlow;
    private final AuthSessionLifecycleUseCase sessionLifecycle;
    private final AuthSecurityQueryUseCase securityQueries;
    private final AccountVerificationService verification;

    public AuthOperations(
            AuthLoginUseCase loginFlow,
            AuthRefreshUseCase refreshFlow,
            AuthSessionLifecycleUseCase sessionLifecycle,
            AuthSecurityQueryUseCase securityQueries,
            AccountVerificationService verification) {
        this.loginFlow = loginFlow;
        this.refreshFlow = refreshFlow;
        this.sessionLifecycle = sessionLifecycle;
        this.securityQueries = securityQueries;
        this.verification = verification;
    }

    public RecoveryEmailChallengeResponse requestRecoveryEmailChallenge(
            String userId, String tenantId, RecoveryEmailChallengeRequest request, AuthAuditContext audit) {
        return requireVerification().requestRecoveryEmailChallenge(userId, tenantId, request.recoveryEmail(), audit.toLegacy());
    }

    public RecoveryEmailVerificationResponse verifyRecoveryEmail(
            String userId, String tenantId, String challengeId, String otp, AuthAuditContext audit) {
        return requireVerification().verifyRecoveryEmail(userId, tenantId, challengeId, otp, audit.toLegacy());
    }

    private AccountVerificationService requireVerification() {
        if (verification == null) throw new IllegalStateException("account verification service is not configured");
        return verification;
    }

    public AuthResponse login(LoginRequest request, AuthClientContext context) {
        // No tenant is known before the user is found, and user_role_assignments' RLS policy hides every row without
        // one: a student, whose only grant is a school-scoped lms.learner assignment, got no permissions or portals
        // back and was refused the student workspace. Same system scope as refresh; every query is keyed by user.
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            return loginFlow.login(request, context);
        }
    }

    /** A one-time code, good for a minute, that signs the desktop app in as this user. */
    public String issueAppCode(String userId, String tenantId, String sessionId) {
        if (sessionLifecycle.isPreview(tenantId, sessionId)) {
            throw new ForbiddenException("a preview session cannot sign in to the desktop app");
        }
        return loginFlow.issueAppCode(tenantId, userId);
    }

    public AuthResponse loginWithAppCode(String code, AuthClientContext context) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            return loginFlow.loginWithAppCode(code, context);
        }
    }

    /** A staff member's session as the class test student whose login id the LMS returned ("Xem như học sinh"). */
    public AuthResponse previewSession(String userId, AuthClientContext context) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            return loginFlow.previewSession(userId, context);
        }
    }

    /** A system administrator's session inside another account ("Vào hộ tài khoản"); the caller checks who and whom. */
    public AuthResponse enteredSession(String userId, AuthClientContext context) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            return loginFlow.enteredSession(userId, context);
        }
    }

    public TokenResponse refresh(RefreshRequest request, AuthClientContext context) {
        // The access token has usually expired, so no tenant is known yet: the token hash finds the session across
        // tenants and refresh_token_history's RLS policy rejects writes without one. Same system scope as the jobs.
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            return refreshFlow.refresh(request, context);
        }
    }

    public void logout(String userId, String tenantId, String sessionId) {
        sessionLifecycle.logout(userId, tenantId, sessionId);
    }

    public int logoutAll(String userId, String tenantId) {
        return sessionLifecycle.logoutAll(userId, tenantId);
    }

    public int logoutOthers(String userId, String tenantId, String sessionId) {
        return sessionLifecycle.logoutOthers(userId, tenantId, sessionId);
    }

    public List<LoginAttemptResponse> loginAttempts(String userId, String email) {
        return securityQueries.loginAttempts(userId, email);
    }

    public IpSecurityStatusResponse ipSecurityStatus(String email, AuthClientContext context) {
        return securityQueries.ipStatus(email, context);
    }
}
