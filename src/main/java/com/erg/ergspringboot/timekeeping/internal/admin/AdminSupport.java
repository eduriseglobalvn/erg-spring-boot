package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkAuditLog;
import com.erg.ergspringboot.timekeeping.persistence.TkAuditLogRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Shared admin helpers: the school belongs to the caller's tenant, audit rows, names, today in Vietnam. */
@Component
class AdminSupport {

    static final String SELF = "timekeeping.self";
    static final String MANAGE = "timekeeping.manage";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final EducationUnitRepository units;
    private final UserRepository users;
    private final TkAuditLogRepository audit;
    private final Clock clock;
    private final TkRequestRepository requests;

    AdminSupport(EducationUnitRepository units, UserRepository users, TkAuditLogRepository audit, Clock clock,
            TkRequestRepository requests) {
        this.requests = requests;
        this.units = units;
        this.users = users;
        this.audit = audit;
        this.clock = clock;
    }

    /** 404 unless {@code schoolId} is an education unit of the tenant (the client never names the tenant). */
    EducationUnit requireSchool(String tenantId, String schoolId) {
        if (schoolId == null || schoolId.isBlank()) throw bad("SCHOOL_REQUIRED", "Chọn cơ sở");
        return units.findByIdAndTenantId(schoolId, tenantId)
                .orElseThrow(() -> notFound("Không tìm thấy cơ sở"));
    }

    /** Choke point of every school-bound admin read/write: 403 outside the caller's scope, then the tenant check above. */
    EducationUnit requireSchool(String tenantId, SchoolScope scope, String schoolId) {
        if (schoolId == null || schoolId.isBlank()) throw bad("SCHOOL_REQUIRED", "Chọn cơ sở");
        scope.require(schoolId);
        return requireSchool(tenantId, schoolId);
    }

    Map<String, String> schoolNames(String tenantId, Collection<String> schoolIds) {
        return units.findByTenantIdOrderByNameAsc(tenantId).stream().filter(u -> schoolIds.contains(u.getId()))
                .collect(Collectors.toMap(EducationUnit::getId, EducationUnit::getName, (a, b) -> a));
    }

    /** Id to name of every school of the tenant inside {@code scope}, by name. */
    Map<String, String> schoolNames(String tenantId, SchoolScope scope) {
        return units.findByTenantIdOrderByNameAsc(tenantId).stream().filter(u -> scope.allows(u.getId()))
                .collect(Collectors.toMap(EducationUnit::getId, EducationUnit::getName, (a, b) -> a, LinkedHashMap::new));
    }

    Map<String, String> names(String tenantId, Collection<String> userIds) {
        if (userIds.isEmpty()) return Map.of();
        return users.findByTenantIdAndIdInAnyStatus(tenantId, userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u.getFullName() == null ? "" : u.getFullName(), (a, b) -> a));
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(WorkContextResolver.ZONE));
    }

    /** Serialises writes of the company rule until commit, so two saves cannot both pass the same check. */
    void lockCompanyRule(String tenantId) {
        requests.advisoryLock("tk-company:" + tenantId);
    }

    /** As {@link #lockCompanyRule}, for one school's policy. */
    void lockSchoolPolicy(String tenantId, String schoolId) {
        requests.advisoryLock("tk-school-policy:" + tenantId + ":" + schoolId);
    }

    Clock clock() {
        return clock;
    }

    void audit(String tenantId, String actorId, String action, String targetType, String targetId,
            Map<String, Object> detail) {
        TkAuditLog row = new TkAuditLog();
        row.setTenantId(tenantId);
        row.setActorId(actorId);
        row.setAction(action);
        row.setTargetType(targetType);
        row.setTargetId(targetId);
        row.setDetail(new LinkedHashMap<>(detail));
        row.setAt(clock.instant());
        audit.save(row);
    }

    /** Audit row for a configuration write: {"before": ..., "after": ...} (null when created / deleted). */
    void auditChange(String tenantId, String actorId, String action, String type, String id,
            Map<String, Object> before, Map<String, Object> after) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("before", before);
        detail.put("after", after);
        audit(tenantId, actorId, action, type, id, detail);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> summary(Object view) {
        return JSON.convertValue(view, LinkedHashMap.class);
    }

    static String text(String value, int max, String code, String message) {
        if (value == null || value.isBlank()) throw bad(code, message);
        if (value.strip().length() > max) throw bad("TEXT_TOO_LONG", "Tối đa " + max + " ký tự");
        return value.strip();
    }

    /** {@code value}, else {@code current} when it is not sent; refused outside {@code min..max}. */
    static int range(Integer value, int current, int min, int max, String label) {
        int v = value == null ? current : value;
        if (v < min || v > max) {
            throw bad("OUT_OF_RANGE", label + " phải từ " + min + " đến " + max);
        }
        return v;
    }

    /** The fields a school's and the company's policy save both set; a null keeps {@code current}'s value. */
    static void setPolicyFields(TkPolicy row, TkPolicy current, Integer lateToleranceMin, Integer lateBlockMin,
            Integer explanationsPerMonth, Integer explanationWindowDays, Integer annualLeaveDays,
            Integer seniorityStepYears, Integer lockDayOfMonth) {
        row.setLateToleranceMin(range(lateToleranceMin, current.getLateToleranceMin(), 0, 60, "Dung sai đi muộn"));
        row.setLateBlockMin(range(lateBlockMin, current.getLateBlockMin(), 1, 120, "Block trừ muộn"));
        row.setExplanationsPerMonth(range(explanationsPerMonth, current.getExplanationsPerMonth(), 0, 31,
                "Số lần giải trình mỗi tháng"));
        row.setExplanationWindowDays(range(explanationWindowDays, current.getExplanationWindowDays(), 1, 31,
                "Hạn giải trình"));
        row.setAnnualLeaveDays(range(annualLeaveDays, current.getAnnualLeaveDays(), 0, 60, "Số ngày phép năm"));
        row.setSeniorityStepYears(range(seniorityStepYears, current.getSeniorityStepYears(), 1, 20,
                "Số năm thâm niên mỗi bậc"));
        row.setLockDayOfMonth(range(lockDayOfMonth, current.getLockDayOfMonth(), 1, 28, "Ngày chốt công"));
    }

    static YearMonth period(String period) {
        try {
            if (period == null || !period.matches("\\d{4}-\\d{2}")) throw new DateTimeParseException("", "", 0);
            return YearMonth.parse(period);
        } catch (DateTimeParseException invalid) {
            throw bad("INVALID_PERIOD", "Kỳ phải có dạng yyyy-MM");
        }
    }

    static TimekeepingException bad(String code, String messageVi) {
        return new TimekeepingException(HttpStatus.BAD_REQUEST, code, messageVi);
    }

    static TimekeepingException conflict(String code, String messageVi) {
        return new TimekeepingException(HttpStatus.CONFLICT, code, messageVi);
    }

    static TimekeepingException notFound(String messageVi) {
        return new TimekeepingException(HttpStatus.NOT_FOUND, "NOT_FOUND", messageVi);
    }
}
