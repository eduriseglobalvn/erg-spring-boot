package com.erg.ergspringboot.notifications.internal.campaign;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.notifications.CampaignAudience;
import com.erg.ergspringboot.notifications.CampaignStatus;
import com.erg.ergspringboot.notifications.NotificationCampaignRequests.CampaignDraftRequest;
import com.erg.ergspringboot.notifications.NotificationCampaignResponses.CampaignResponse;
import com.erg.ergspringboot.notifications.NotificationPriority;
import com.erg.ergspringboot.notifications.persistence.NotificationCampaignEntity;
import com.erg.ergspringboot.notifications.persistence.NotificationCampaignRepository;
import com.erg.ergspringboot.platform.security.ErgPolicyService;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.users.UserAuthorizationPort;
import com.erg.ergspringboot.users.UserAuthorizationProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Campaign writes. Every write locks the campaign row and checks the sender's scope (AudienceScopeGuard) before
 * anything is stored; a send only marks the campaign SENDING, {@link CampaignFanOut} writes the messages.
 */
@Service
public class NotificationCampaignService {

    private static final Logger log = LoggerFactory.getLogger(NotificationCampaignService.class);
    private static final Set<String> RECIPIENT_ROLES = Set.of("TEACHER", "STUDENT", "STAFF");
    private static final int MAX_LIST_SIZE = NotificationAudienceResolver.MAX_RECIPIENTS;
    private static final int MAX_SCHEDULE_DAYS = 30;
    /** Same alternatives as {@code @NotificationCampaignSend}. */
    private static final List<String> SEND_GATE = List.of("notification.campaign.send", "*");

    private final NotificationCampaignRepository campaigns;
    private final AudienceScopeGuard guard;
    private final NotificationAudienceResolver resolver;
    private final CampaignFanOut fanOut;
    private final NotificationCampaignQueryService queries;
    private final UserAuthorizationPort authorizations;
    private final UserDirectoryPort users;
    private final ErgPolicyService policy;
    private final Clock clock;

    @Autowired
    public NotificationCampaignService(NotificationCampaignRepository campaigns, AudienceScopeGuard guard,
            NotificationAudienceResolver resolver, CampaignFanOut fanOut,
            NotificationCampaignQueryService queries, UserAuthorizationPort authorizations, UserDirectoryPort users,
            ErgPolicyService policy) {
        this(campaigns, guard, resolver, fanOut, queries, authorizations, users, policy, Clock.systemUTC());
    }

    NotificationCampaignService(NotificationCampaignRepository campaigns, AudienceScopeGuard guard,
            NotificationAudienceResolver resolver, CampaignFanOut fanOut,
            NotificationCampaignQueryService queries, UserAuthorizationPort authorizations, UserDirectoryPort users,
            ErgPolicyService policy, Clock clock) {
        this.campaigns = campaigns;
        this.guard = guard;
        this.resolver = resolver;
        this.fanOut = fanOut;
        this.queries = queries;
        this.authorizations = authorizations;
        this.users = users;
        this.policy = policy;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AudienceBreakdown estimate(CampaignActor actor, CampaignAudience requested) {
        CampaignAudience audience = validated(requested);
        guard.assertAllowed(actor, audience);
        return resolver.resolve(actor.tenantId(), audience).breakdown();
    }

    @Transactional
    public CampaignResponse create(CampaignActor actor, CampaignDraftRequest request) {
        NotificationPriority priority = priority(request.priority());
        CampaignAudience audience = validated(request.audience());
        guard.assertAllowed(actor, audience);
        requireValidExpiry(request.expiresAt(), null);
        NotificationCampaignEntity campaign = new NotificationCampaignEntity();
        campaign.setTenantId(actor.tenantId());
        campaign.setCreatedBy(actor.userId());
        campaign.setSenderRole(guard.isAdmin(actor) || guard.isUnitAdmin(actor) ? "ADMIN" : "TEACHER");
        campaign.setStatus(CampaignStatus.DRAFT);
        apply(campaign, request, priority, audience);
        campaign.setEstimatedCount(resolver.resolve(actor.tenantId(), audience).breakdown().total());
        return queries.toResponse(campaigns.save(campaign));
    }

    @Transactional
    public CampaignResponse update(CampaignActor actor, String id, CampaignDraftRequest request) {
        NotificationPriority priority = priority(request.priority());
        CampaignAudience audience = validated(request.audience());
        NotificationCampaignEntity campaign = lockOwned(actor, id);
        requireEditable(campaign, "Chỉ sửa được thông báo nháp hoặc đang hẹn giờ");
        guard.assertAllowed(actor, audience);
        requireValidExpiry(request.expiresAt(), campaign.getScheduledAt());
        apply(campaign, request, priority, audience);
        campaign.setEstimatedCount(resolver.resolve(actor.tenantId(), audience).breakdown().total());
        return queries.toResponse(campaigns.save(campaign));
    }

    /**
     * Validates and marks the campaign SENDING; the fan-out itself runs after commit ({@link CampaignFanOut}). A
     * replay on a SENDING or SENT campaign returns its current state and enqueues nothing.
     */
    @Transactional
    public CampaignResponse send(CampaignActor actor, String id) {
        NotificationCampaignEntity campaign = lockOwned(actor, id);
        if (campaign.getStatus() == CampaignStatus.SENDING || campaign.getStatus() == CampaignStatus.SENT) {
            return queries.toResponse(campaign);
        }
        requireEditable(campaign, "Thông báo đã được gửi hoặc đã huỷ");
        guard.assertAllowed(actor, campaign.getAudience());
        requireValidExpiry(campaign.getExpiresAt(), null);
        startSending(campaign);
        fanOut.triggerAfterCommit(campaign.getTenantId(), campaign.getId());
        return queries.toResponse(campaign);
    }

    @Transactional
    public CampaignResponse schedule(CampaignActor actor, String id, OffsetDateTime scheduledAt) {
        OffsetDateTime now = now();
        if (scheduledAt == null || !scheduledAt.isAfter(now)) {
            throw new BadRequestException("Thời điểm hẹn phải ở tương lai");
        }
        if (scheduledAt.isAfter(now.plusDays(MAX_SCHEDULE_DAYS))) {
            throw new BadRequestException("Chỉ hẹn tối đa 30 ngày tới");
        }
        NotificationCampaignEntity campaign = lockOwned(actor, id);
        requireEditable(campaign, "Thông báo đã được gửi hoặc đã huỷ");
        guard.assertAllowed(actor, campaign.getAudience());
        requireValidExpiry(campaign.getExpiresAt(), scheduledAt);
        campaign.setScheduledAt(scheduledAt);
        campaign.setStatus(CampaignStatus.SCHEDULED);
        return queries.toResponse(campaigns.save(campaign));
    }

    @Transactional
    public CampaignResponse cancel(CampaignActor actor, String id) {
        NotificationCampaignEntity campaign = lockOwned(actor, id);
        if (campaign.getStatus() != CampaignStatus.SCHEDULED) {
            throw new ConflictException("Chỉ huỷ được thông báo đang hẹn giờ");
        }
        campaign.setStatus(CampaignStatus.CANCELLED);
        return queries.toResponse(campaigns.save(campaign));
    }

    /**
     * Job path: the conditional SCHEDULED -> SENDING update is the double-dispatch guard (0 rows: someone else
     * has it, or it was cancelled). The creator's current roles and scope are checked here; the job then fans the
     * SENDING campaign out (recipients are resolved at that moment). True when this call claimed it.
     */
    @Transactional
    public boolean dispatchDue(String tenantId, String id) {
        if (campaigns.claimDue(tenantId, id, now()) == 0) {
            return false;
        }
        NotificationCampaignEntity campaign = campaigns.findByTenantIdAndId(tenantId, id).orElseThrow();
        try {
            guard.assertAllowed(creator(tenantId, campaign.getCreatedBy()), campaign.getAudience());
        } catch (AccessDeniedException denied) {
            log.warn("Scheduled campaign {} failed: creator {} is no longer allowed to reach its audience",
                    id, campaign.getCreatedBy());
            campaign.setStatus(CampaignStatus.FAILED);
            campaigns.save(campaign);
            return false;
        }
        return true;
    }

    /** After a rolled-back dispatch: terminal FAILED so the job does not retry it every minute. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(String tenantId, String id) {
        campaigns.transition(tenantId, id, List.of(CampaignStatus.SCHEDULED, CampaignStatus.SENDING),
                CampaignStatus.FAILED, now());
    }

    /** Reads ids only (size cap and "nobody" checks, no inserts); the recipients are written by the fan-out. */
    private void startSending(NotificationCampaignEntity campaign) {
        int recipients = resolver.resolve(campaign.getTenantId(), campaign.getAudience()).breakdown().total();
        if (recipients == 0) {
            throw new BadRequestException("Không có người nhận nào trong phạm vi đã chọn");
        }
        campaign.setResolvedCount(recipients);
        campaign.setStatus(CampaignStatus.SENDING);
        campaigns.save(campaign);
    }

    /**
     * The creator as they are now. An inactive or missing account, or one the HTTP gate would now refuse (same
     * ErgPolicyService decision and permission list as {@code @NotificationCampaignSend}: wildcard grants count,
     * any matching deny wins), is nobody, so the guard denies and the campaign ends FAILED.
     */
    private CampaignActor creator(String tenantId, String userId) {
        boolean active = users.findByTenantIdAndIds(tenantId, List.of(userId)).stream()
                .anyMatch(user -> user.status() == null || "ACTIVE".equalsIgnoreCase(user.status()));
        if (!active) {
            return CampaignActor.none(tenantId, userId);
        }
        return authorizations.findEffective(userId, tenantId)
                .filter(grants -> policy.isAllowedAny(principal(tenantId, userId, grants), null, tenantId, SEND_GATE))
                .map(grants -> CampaignActor.of(tenantId, userId, grants.roleNames(), grants.effectivePermissions(),
                        grants.deniedPermissions()))
                .orElseGet(() -> CampaignActor.none(tenantId, userId));
    }

    /**
     * The principal the HTTP gate would see for this user: role + user grants, user denies. Names are normalised
     * (the policy matches case-sensitively, so a mixed-case DENY row must not fail open).
     */
    private static ErgPrincipal principal(String tenantId, String userId, UserAuthorizationProjection grants) {
        List<String> granted = normalised(java.util.stream.Stream.concat(
                grants.rolePermissions().stream(), grants.grantedPermissions().stream()).toList());
        return ErgPrincipal.authenticated(userId, null, tenantId, grants.roleNames(), granted,
                normalised(grants.deniedPermissions()), List.of(), "erg", "", java.util.Map.of());
    }

    private static List<String> normalised(List<String> permissions) {
        return permissions.stream().filter(java.util.Objects::nonNull)
                .map(permission -> permission.trim().toLowerCase(Locale.ROOT)).distinct().toList();
    }

    private NotificationCampaignEntity lockOwned(CampaignActor actor, String id) {
        return campaigns.lockByTenantIdAndId(actor.tenantId(), id)
                .filter(campaign -> guard.isAdmin(actor) || actor.userId().equals(campaign.getCreatedBy()))
                .orElseThrow(NotificationCampaignQueryService::notFound);
    }

    private static void requireEditable(NotificationCampaignEntity campaign, String message) {
        if (campaign.getStatus() != CampaignStatus.DRAFT && campaign.getStatus() != CampaignStatus.SCHEDULED) {
            throw new ConflictException(message);
        }
    }

    /** {@code scheduledAt} null: sent now or not planned yet. */
    private void requireValidExpiry(OffsetDateTime expiresAt, OffsetDateTime scheduledAt) {
        if (expiresAt == null) {
            return;
        }
        if (!expiresAt.isAfter(now())) {
            throw new BadRequestException("Thời điểm hết hạn phải ở tương lai");
        }
        if (scheduledAt != null && !expiresAt.isAfter(scheduledAt)) {
            throw new BadRequestException("Thời điểm hết hạn phải sau thời điểm hẹn gửi");
        }
    }

    private static void apply(NotificationCampaignEntity campaign, CampaignDraftRequest request,
            NotificationPriority priority, CampaignAudience audience) {
        campaign.setTitle(request.title().trim());
        campaign.setBody(request.body().trim());
        campaign.setPriority(priority);
        campaign.setAudience(audience);
        campaign.setRequireReadAck(request.requireReadAck());
        campaign.setPushEnabled(request.pushEnabled() == null || request.pushEnabled());
        campaign.setExpiresAt(request.expiresAt());
        campaign.setShowBanner(request.showBanner() == null || request.showBanner());
    }

    /** Legacy inbox values ('normal', 'high') stay readable but are never written by campaigns. */
    private static NotificationPriority priority(String value) {
        if (value == null || value.isBlank()) {
            return NotificationPriority.INFO;
        }
        try {
            return NotificationPriority.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new BadRequestException("Mức độ chỉ gồm INFO, IMPORTANT, URGENT");
        }
    }

    private static CampaignAudience validated(CampaignAudience audience) {
        if (audience == null) {
            throw new BadRequestException("Chọn ít nhất một người nhận");
        }
        List<String> roles = audience.roles().stream().map(role -> role.trim().toUpperCase(Locale.ROOT))
                .distinct().toList();
        if (!RECIPIENT_ROLES.containsAll(roles)) {
            throw new BadRequestException("Vai trò nhận chỉ gồm TEACHER, STUDENT, STAFF");
        }
        for (List<String> ids : List.of(audience.schoolIds(), audience.gradeIds(), audience.classIds(),
                audience.groupIds(), audience.userIds())) {
            if (ids.size() > MAX_LIST_SIZE) {
                throw new BadRequestException("Mỗi danh sách người nhận tối đa 5.000 mục");
            }
        }
        CampaignAudience normalized = new CampaignAudience(audience.wholeTenant(), audience.schoolIds(),
                audience.gradeIds(), audience.classIds(), audience.groupIds(), roles, audience.userIds());
        if (!normalized.wholeTenant() && roles.isEmpty() && normalized.schoolIds().isEmpty()
                && normalized.gradeIds().isEmpty() && normalized.classIds().isEmpty()
                && normalized.groupIds().isEmpty() && normalized.userIds().isEmpty()) {
            throw new BadRequestException("Chọn ít nhất một người nhận");
        }
        return normalized;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}
