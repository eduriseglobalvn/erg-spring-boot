package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.CompanyPolicy;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.CompanySettings;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.CompanySettingsCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ShiftConfig;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.schedule.SchoolSetupCache;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicyRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.timekeeping.persistence.TkShiftRepository;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The company-wide rule's settings: its policy, shown with the company's shifts. Tenant-wide managers only. */
@Service
public class CompanySettingsService {

    private final TkShiftRepository shifts;
    private final TkPolicyRepository policies;
    private final AdminSupport support;
    private final SchoolSetupCache setups;

    CompanySettingsService(TkShiftRepository shifts, TkPolicyRepository policies, AdminSupport support,
            SchoolSetupCache setups) {
        this.shifts = shifts;
        this.policies = policies;
        this.support = support;
        this.setups = setups;
    }

    @Transactional(readOnly = true)
    public CompanySettings companySettings(String tenantId, SchoolScope scope) {
        scope.requireWide();
        return new CompanySettings(company(companyPolicy(tenantId, support.today())), companyShifts(tenantId));
    }

    /** Saves the company policy from today: today's row is updated, else a new one is written. */
    @Transactional
    public CompanySettings saveCompanySettings(String tenantId, SchoolScope scope, String actorId,
            CompanySettingsCommand c) {
        scope.requireWide();
        if (c == null) throw AdminSupport.bad("BODY_REQUIRED", "Thiếu dữ liệu");
        support.lockCompanyRule(tenantId);
        LocalDate today = support.today();
        TkPolicy now = companyPolicy(tenantId, today);
        if (now.getId() != null && (c.expectedUpdatedAt() == null || !c.expectedUpdatedAt().toInstant()
                .truncatedTo(ChronoUnit.MILLIS).equals(now.getUpdatedAt().toInstant().truncatedTo(ChronoUnit.MILLIS)))) {
            throw AdminSupport.conflict("STALE_SETTINGS", "Cấu hình vừa được người khác sửa, tải lại rồi lưu lại");
        }
        CompanyPolicy before = company(now);
        TkPolicy row = today.equals(now.getEffectiveFrom()) && now.getId() != null ? now : new TkPolicy();
        row.setTenantId(tenantId);
        row.setEffectiveFrom(today);
        row.setRequireFace(false);
        row.setAllowOutside(false);
        AdminSupport.setPolicyFields(row, now, c.lateToleranceMin(), c.lateBlockMin(), c.explanationsPerMonth(),
                c.explanationWindowDays(), c.annualLeaveDays(), c.seniorityStepYears(), c.lockDayOfMonth());
        row.setInOpensBeforeMin(AdminSupport.range(c.inOpensBeforeMin(), before.inOpensBeforeMin(), 0, 720,
                "Số phút mở chấm vào trước ca"));
        row.setOutClosesAtMin(AdminSupport.range(c.outClosesAtMin(), before.outClosesAtMin(), 1, 1440,
                "Giờ đóng chấm ra (phút từ 0:00)"));
        row.setInRemindAfterStartMin(AdminSupport.range(c.inRemindAfterStartMin(), before.inRemindAfterStartMin(), 0, 720,
                "Số phút nhắc chấm vào sau giờ vào ca"));
        row.setOutRemindAfterEndMin(AdminSupport.range(c.outRemindAfterEndMin(), before.outRemindAfterEndMin(), 0, 720,
                "Số phút nhắc chấm ra sau giờ tan ca"));
        row.setSchoolInOpensBeforeMin(AdminSupport.range(c.schoolInOpensBeforeMin(), before.schoolInOpensBeforeMin(), 5,
                240, "Số phút mở chấm vào tại trường trước tiết đầu"));
        row.setSchoolInRemindBeforeMin(AdminSupport.range(c.schoolInRemindBeforeMin(), before.schoolInRemindBeforeMin(),
                0, 240, "Số phút nhắc chấm vào tại trường trước tiết đầu"));
        row.setSchoolOutClosesAfterMin(AdminSupport.range(c.schoolOutClosesAfterMin(), before.schoolOutClosesAfterMin(),
                5, 240, "Số phút đóng chấm ra tại trường sau tiết cuối"));
        if (row.getSchoolInRemindBeforeMin() > row.getSchoolInOpensBeforeMin()) {
            throw AdminSupport.bad("OUT_OF_RANGE", "Giờ nhắc chấm vào tại trường (trước tiết đầu "
                    + row.getSchoolInRemindBeforeMin() + " phút) không được sớm hơn giờ mở chấm vào (trước "
                    + row.getSchoolInOpensBeforeMin() + " phút)");
        }
        for (TkShift shift : shifts.findByTenantIdAndSchoolIdAndActiveTrueOrderByStartTimeAsc(tenantId, null)) {
            int start = shift.getStartTime().toSecondOfDay() / 60;
            int end = shift.getEndTime().toSecondOfDay() / 60;
            if (end >= row.getOutClosesAtMin()) {
                throw AdminSupport.bad("OUT_OF_RANGE",
                        "Giờ đóng chấm ra phải sau giờ tan của \"" + shift.getName() + "\"");
            }
            // only a sent reminder is checked: a kept one may be in a field the admin does not see
            if (c.inRemindAfterStartMin() != null && start + c.inRemindAfterStartMin() >= end) {
                throw AdminSupport.bad("OUT_OF_RANGE",
                        "Số phút nhắc chấm vào sau giờ vào ca phải nhắc trước giờ tan của \"" + shift.getName() + "\"");
            }
            if (c.outRemindAfterEndMin() != null && end + c.outRemindAfterEndMin() >= row.getOutClosesAtMin()) {
                throw AdminSupport.bad("OUT_OF_RANGE", "Số phút nhắc chấm ra sau giờ tan ca phải nhắc trước giờ đóng"
                        + " chấm ra, tính theo ca \"" + shift.getName() + "\"");
            }
        }
        CompanyPolicy saved = company(policies.saveAndFlush(row));
        policies.deleteByTenantIdAndSchoolIdAndEffectiveFromAfter(tenantId, null, today);
        setups.evict(tenantId, SchoolSetupCache.COMPANY);
        support.auditChange(tenantId, actorId, "UPDATE_POLICY", "POLICY", row.getId(), AdminSupport.summary(before),
                AdminSupport.summary(saved));
        return new CompanySettings(saved, companyShifts(tenantId));
    }

    /** The company row in force, read from the database (a cached one could hide another save); else the defaults. */
    TkPolicy companyPolicy(String tenantId, LocalDate date) {
        return policies.findFirstByTenantIdAndSchoolIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
                tenantId, null, date).orElseGet(TkPolicy::new);
    }

    private List<ShiftConfig> companyShifts(String tenantId) {
        return shifts.findByTenantIdAndSchoolIdOrderByStartTimeAsc(tenantId, null).stream()
                .filter(s -> s.getReplacedBy() == null)
                .map(SiteShiftConfigService::shift).toList();
    }

    private static CompanyPolicy company(TkPolicy p) {
        return new CompanyPolicy(p.getLateToleranceMin(), p.getLateBlockMin(), p.getExplanationsPerMonth(),
                p.getExplanationWindowDays(), p.getAnnualLeaveDays(), p.getSeniorityStepYears(), p.getLockDayOfMonth(),
                p.getInOpensBeforeMin(), p.getOutClosesAtMin(), p.getInRemindAfterStartMin(),
                p.getOutRemindAfterEndMin(), p.getSchoolInOpensBeforeMin(), p.getSchoolInRemindBeforeMin(),
                p.getSchoolOutClosesAfterMin(), p.getEffectiveFrom(), p.getUpdatedAt());
    }
}
