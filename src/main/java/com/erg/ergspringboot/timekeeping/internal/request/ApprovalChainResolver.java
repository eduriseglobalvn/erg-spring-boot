package com.erg.ergspringboot.timekeeping.internal.request;

import com.erg.ergspringboot.timekeeping.RequestType;
import com.erg.ergspringboot.timekeeping.TimekeepingRequestViews.ApproverRef;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.users.persistence.EmployeeProfile;
import com.erg.ergspringboot.users.persistence.EmployeeProfileRepository;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScope;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScopeRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Who approves a request, step by step (D4). The chain comes from the school policy's {@code approval_chains}
 * ({@code {"LEAVE":[{"minDays":0,"steps":["MANAGER"]},...]}}: the entry with the greatest {@code minDays} not above
 * the requested days), else the built-in defaults. {@code MANAGER} = the requester's {@code EmployeeProfile.managerId}
 * when that user is active; {@code SCHOOL_ROLE:X} = active {@code timekeeping.approve} holders in the school (the X label is
 * only a title; all of them hold the step). Only holders of {@code timekeeping.approve} in the tenant are kept, since nobody else can call the
 * approval API. A step with nobody falls back to the school's {@code timekeeping.approve} holders. The requester never
 * approves their own request: such a step is SKIPPED. When every step is skipped, one ESCALATION step goes to another
 * approve holder of the school, else to the tenant's {@code timekeeping.manage} holders; if still nobody, every step
 * stays skipped and the caller refuses the request.
 */
@Component
public class ApprovalChainResolver {

    public static final String MANAGER = "MANAGER";
    /** Someone of Phòng đào tạo, picked by the requester of an explanation. */
    public static final String PDT = "PDT";
    public static final String ESCALATION = "ESCALATION";
    static final String SCHOOL_ROLE = "SCHOOL_ROLE:";
    static final String VICE_PRINCIPAL = SCHOOL_ROLE + "VICE_PRINCIPAL";
    private static final String ADMIN_PORTAL = "admin.workspace.access";
    private static final String WILDCARD = "*";
    private static final String PDT_ROLE = "pdt_operator";
    private static final String TEACHER_ACCOUNT = "TEACHER";
    private static final String HEAD = "trưởng";
    private static final String APPROVE = "timekeeping.approve";
    private static final String MANAGE = "timekeeping.manage";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger log = LoggerFactory.getLogger(ApprovalChainResolver.class);

    /** {@code approverIds} is empty exactly when {@code skipped}. */
    public record ChainStep(int stepNo, String resolver, List<String> approverIds, boolean skipped) {}

    private final EmployeeProfileRepository profiles;
    private final UserRepository users;
    private final UserAccessScopeRepository scopes;
    private final WorkContextResolver context;
    private final Clock clock;

    ApprovalChainResolver(EmployeeProfileRepository profiles, UserRepository users, UserAccessScopeRepository scopes,
            WorkContextResolver context, Clock clock) {
        this.profiles = profiles;
        this.users = users;
        this.scopes = scopes;
        this.context = context;
        this.clock = clock;
    }

    /** The approvers a requester would get (preview): every approver of every non-skipped step, with names. */
    public List<ApproverRef> resolveChain(String tenantId, String requesterId, RequestType type, BigDecimal days) {
        return context.schoolOf(tenantId, requesterId)
                .map(school -> refs(tenantId, resolve(tenantId, school, requesterId, type, days)))
                .orElse(List.of());
    }

    public List<ApproverRef> refs(String tenantId, List<ChainStep> steps) {
        Set<String> ids = steps.stream().flatMap(s -> s.approverIds().stream()).collect(Collectors.toSet());
        Map<String, String> names = names(tenantId, ids);
        List<ApproverRef> refs = new ArrayList<>();
        for (ChainStep step : steps) {
            for (String id : step.approverIds()) {
                refs.add(new ApproverRef(step.stepNo(), step.resolver(), id, names.get(id), title(step.resolver())));
            }
        }
        return refs;
    }

    public Map<String, String> names(String tenantId, Collection<String> userIds) {
        if (userIds.isEmpty()) return Map.of();
        return users.findByTenantIdAndIdInAnyStatus(tenantId, userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u.getFullName() == null ? "" : u.getFullName(), (a, b) -> a));
    }

    public List<ChainStep> resolve(String tenantId, String schoolId, String requesterId, RequestType type, BigDecimal days) {
        LocalDate today = LocalDate.now(clock.withZone(WorkContextResolver.ZONE));
        Holders holders = new Holders(tenantId, schoolId, today);
        List<ChainStep> steps = new ArrayList<>();
        int stepNo = 1;
        for (String resolver : resolvers(context.schoolPolicyFor(tenantId, schoolId, today).getApprovalChains(), type, days)) {
            List<String> candidates =
                    holders.canApprove(candidates(tenantId, schoolId, requesterId, resolver), requesterId);
            List<String> approvers = without(candidates.isEmpty() ? holders.approve() : candidates, requesterId);
            steps.add(new ChainStep(stepNo++, resolver, approvers, approvers.isEmpty()));
        }
        if (steps.stream().allMatch(ChainStep::skipped)) {
            List<String> escalated = without(holders.approve(), requesterId);
            if (escalated.isEmpty()) {
                escalated = without(users.findActiveUserIdsHoldingPermission(tenantId, MANAGE, today), requesterId);
            }
            if (!escalated.isEmpty()) steps.add(new ChainStep(stepNo, ESCALATION, escalated, false));
        }
        return steps;
    }

    /**
     * Who an explanation may be sent to, the suggested person first: the direct manager, then the head(s) of Phòng đào tạo
     * (a job title with "Trưởng"), or everybody of Phòng đào tạo when no title says who leads it. All hold
     * {@code timekeeping.approve} or every permission; a teacher's account, the requester and a manager who cannot open the admin portal, where
     * requests are approved, are never offered. With nobody left: the people the school's own chain would ask, teachers left out.
     */
    public List<ApproverRef> explanationApprovers(String tenantId, String schoolId, String requesterId) {
        LocalDate today = LocalDate.now(clock.withZone(WorkContextResolver.ZONE));
        Holders holders = new Holders(tenantId, schoolId, today);
        List<String> manager = notTeachers(tenantId,
                without(candidates(tenantId, schoolId, requesterId, MANAGER), requesterId));
        if (!manager.isEmpty()) {
            Set<String> everything = Set.copyOf(users.findActiveUserIdsHoldingPermission(tenantId, WILDCARD, today));
            Set<String> portal = Set.copyOf(users.findActiveUserIdsHoldingPermission(tenantId, ADMIN_PORTAL, today));
            List<String> able = holders.canApprove(manager, requesterId);
            manager = manager.stream()
                    .filter(id -> everything.contains(id) || (portal.contains(id) && able.contains(id))).toList();
        }
        List<String> direct = manager;
        List<String> pdt = without(holders.canApprove(users.findActiveUserIdsHoldingRole(tenantId, PDT_ROLE), requesterId),
                requesterId).stream().filter(id -> !direct.contains(id)).toList();
        Map<String, String> jobs = pdt.isEmpty() ? Map.of() : profiles.findByTenantIdAndUserIdIn(tenantId, pdt).stream()
                .filter(p -> p.getJobTitle() != null && !p.getJobTitle().isBlank())
                .collect(Collectors.toMap(EmployeeProfile::getUserId, p -> p.getJobTitle().trim(), (a, b) -> a));
        List<String> heads = pdt.stream()
                .filter(id -> jobs.getOrDefault(id, "").toLowerCase(Locale.ROOT).startsWith(HEAD)).toList();
        List<String> offered = heads.isEmpty() ? pdt : heads;
        if (direct.isEmpty() && offered.isEmpty()) {
            List<ApproverRef> chain = refs(tenantId, resolve(tenantId, schoolId, requesterId, RequestType.EXPLANATION, BigDecimal.ZERO));
            List<String> kept = notTeachers(tenantId, chain.stream().map(ApproverRef::userId).distinct().toList());
            return chain.stream().filter(ref -> kept.contains(ref.userId())).toList();
        }
        Map<String, String> names = names(tenantId, Stream.concat(direct.stream(), offered.stream()).toList());
        return Stream.concat(
                direct.stream().map(id -> new ApproverRef(1, MANAGER, id, names.get(id), title(MANAGER))),
                offered.stream().map(id -> new ApproverRef(1, PDT, id, names.get(id), jobs.getOrDefault(id, title(PDT)))))
                .toList();
    }

    /** {@code chain} with its first open step held by {@code approverId} alone; 422 when that person was not offered. */
    public List<ChainStep> sentTo(String tenantId, String schoolId, String requesterId, String approverId, List<ChainStep> chain) {
        ApproverRef chosen = explanationApprovers(tenantId, schoolId, requesterId).stream()
                .filter(ref -> ref.userId().equals(approverId)).findFirst().orElseThrow(() ->
                        RequestRules.unprocessable("APPROVER_NOT_ALLOWED", "Người duyệt này không còn nhận giải trình, hãy chọn người khác"));
        int first = chain.stream().filter(s -> !s.skipped()).findFirst().map(ChainStep::stepNo).orElse(chain.size() + 1);
        ChainStep step = new ChainStep(first, chosen.resolver(), List.of(approverId), false);
        List<ChainStep> sent = new ArrayList<>(chain.stream().filter(s -> s.stepNo() < first).toList());
        sent.add(step);
        chain.stream().filter(s -> s.stepNo() > first).forEach(sent::add);
        return sent;
    }

    private List<String> notTeachers(String tenantId, List<String> ids) {
        if (ids.isEmpty()) return ids;
        Set<String> teachers = users.findByTenantIdAndIdIn(tenantId, ids).stream()
                .filter(u -> TEACHER_ACCOUNT.equalsIgnoreCase(u.getAccountType())).map(User::getId).collect(Collectors.toSet());
        return ids.stream().filter(id -> !teachers.contains(id)).toList();
    }

    static String title(String resolver) {
        if (PDT.equals(resolver)) return "Phòng đào tạo";
        if (MANAGER.equals(resolver)) return "Quản lý trực tiếp";
        if (VICE_PRINCIPAL.equals(resolver)) return "Phó hiệu trưởng";
        return "Người duyệt";
    }

    private List<String> candidates(String tenantId, String schoolId, String requesterId, String resolver) {
        if (MANAGER.equals(resolver)) {
            String managerId = profiles.findByUserIdAndTenantId(requesterId, tenantId)
                    .map(EmployeeProfile::getManagerId).filter(id -> !id.isBlank()).orElse(null);
            if (managerId == null) return List.of();
            if (managerId.equals(requesterId)) return List.of(managerId);
            return users.findByTenantIdAndIdIn(tenantId, List.of(managerId)).isEmpty() ? List.of() : List.of(managerId);
        }
        if (resolver.startsWith(SCHOOL_ROLE)) {
            // No role names: every SCHOOL_ROLE step is held by the school's active timekeeping.approve holders.
            LocalDate today = LocalDate.now(clock.withZone(WorkContextResolver.ZONE));
            return inSchool(users.findActiveUserIdsHoldingPermission(tenantId, APPROVE, today), schoolId);
        }
        log.warn("Unknown approval resolver in tenant {}: {}", tenantId, resolver);
        return List.of();
    }

    private List<String> inSchool(List<String> userIds, String schoolId) {
        if (userIds.isEmpty()) return List.of();
        Set<String> members = scopes.findByUserIdInOrderByCreatedAtAsc(userIds).stream()
                .filter(scope -> schoolId.equals(scope.getEducationUnitId()))
                .map(UserAccessScope::getUserId).collect(Collectors.toSet());
        return userIds.stream().filter(members::contains).distinct().toList();
    }

    private static List<String> without(List<String> ids, String requesterId) {
        return ids.stream().filter(id -> !id.equals(requesterId)).toList();
    }

    /** Configured chain for the type, else the defaults (LEAVE under 1 day: manager only). Bad JSON: defaults. */
    static List<String> resolvers(String json, RequestType type, BigDecimal days) {
        try {
            Object entries = JSON.readValue(json == null || json.isBlank() ? "{}" : json, Map.class).get(type.name());
            List<String> best = null;
            BigDecimal bestMin = null;
            if (entries instanceof List<?> list) {
                for (Object entry : list) {
                    if (!(entry instanceof Map<?, ?> rule) || !(rule.get("steps") instanceof List<?> steps)) continue;
                    BigDecimal min = rule.get("minDays") instanceof Number n ? new BigDecimal(n.toString()) : BigDecimal.ZERO;
                    if (min.compareTo(days) <= 0 && (bestMin == null || min.compareTo(bestMin) > 0) && !steps.isEmpty()) {
                        bestMin = min;
                        best = steps.stream().map(String::valueOf).toList();
                    }
                }
            }
            if (best != null) return best;
        } catch (RuntimeException invalid) {
            log.warn("Invalid approval_chains for {}: {}", type, invalid.getClass().getSimpleName());
        }
        return switch (type) {
            case LEAVE -> days.compareTo(BigDecimal.ONE) < 0 ? List.of(MANAGER) : List.of(MANAGER, VICE_PRINCIPAL);
            case BUSINESS -> List.of(MANAGER, VICE_PRINCIPAL);
            case EXPLANATION, WFH -> List.of(MANAGER);
        };
    }

    /** The school's approve holders, read once per resolution. */
    private final class Holders {
        private final String tenantId;
        private final String schoolId;
        private final LocalDate today;
        private List<String> approve;
        private Set<String> tenantApprove;

        Holders(String tenantId, String schoolId, LocalDate today) {
            this.tenantId = tenantId;
            this.schoolId = schoolId;
            this.today = today;
        }

        List<String> approve() {
            if (approve == null) approve = inSchool(List.copyOf(tenantApprove()), schoolId);
            return approve;
        }

        /** The ids that hold approve anywhere in the tenant; the requester is kept so their own step is skipped. */
        List<String> canApprove(List<String> ids, String requesterId) {
            if (ids.isEmpty()) return ids;
            return ids.stream().filter(id -> id.equals(requesterId) || tenantApprove().contains(id)).toList();
        }

        private Set<String> tenantApprove() {
            if (tenantApprove == null) {
                tenantApprove = new LinkedHashSet<>(users.findActiveUserIdsHoldingPermission(tenantId, APPROVE, today));
            }
            return tenantApprove;
        }
    }

}
