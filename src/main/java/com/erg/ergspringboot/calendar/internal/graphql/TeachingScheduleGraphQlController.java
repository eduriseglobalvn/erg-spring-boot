package com.erg.ergspringboot.calendar.internal.graphql;

import com.erg.ergspringboot.calendar.CalendarScopeService;
import com.erg.ergspringboot.calendar.TeachingScheduleOperations;
import com.erg.ergspringboot.calendar.TeachingScheduleDraftInput;
import com.erg.ergspringboot.calendar.authorization.CalendarCreate;
import com.erg.ergspringboot.calendar.authorization.CalendarDelete;
import com.erg.ergspringboot.calendar.authorization.CalendarPublish;
import com.erg.ergspringboot.calendar.authorization.CalendarRead;
import com.erg.ergspringboot.calendar.authorization.CalendarUpdate;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.BatchResponse;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.DraftResultResponse;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.PeriodTemplateResponse;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.SchoolTravelTimeResponse;
import com.erg.ergspringboot.exception.NotImplementedException;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/**
 * Teaching schedule v2 operations (KE_HOACH_LICH_DAY.md 4.2). Operations whose task has not landed yet (B6-B8) throw
 * NOT_IMPLEMENTED so the frontend can sync the schema first.
 */
@Controller
public class TeachingScheduleGraphQlController {

    private static final String CODE = "NOT_IMPLEMENTED";
    private static final String[] MANAGE = {"lms.schedule.manage", "lms.manage", "*"};

    private final TeachingScheduleOperations schedule;
    private final GraphQlAccessSupport accessSupport;
    private final CalendarScopeService scopeService;

    public TeachingScheduleGraphQlController(TeachingScheduleOperations schedule, GraphQlAccessSupport accessSupport,
            CalendarScopeService scopeService) {
        this.schedule = schedule;
        this.accessSupport = accessSupport;
        this.scopeService = scopeService;
    }

    @SchemaMapping(typeName = "LcmsQuery", field = "teachingPeriodTemplates")
    @CalendarRead
    public List<PeriodTemplateResponse> teachingPeriodTemplates() {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        return schedule.periodTemplates(accessSupport.verifiedTenantId(principal, null));
    }

    @SchemaMapping(typeName = "LcmsQuery", field = "schoolTravelTimes")
    @CalendarRead
    public List<SchoolTravelTimeResponse> schoolTravelTimes(
            @Argument String search, @Argument int page, @Argument int size) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        return schedule.travelTimes(accessSupport.verifiedTenantId(principal, null), search, page, size);
    }

    @MutationMapping
    public SchoolTravelTimeResponse upsertSchoolTravelTime(
            @Argument String schoolAId, @Argument String schoolBId, @Argument int minutes) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, MANAGE);
        scopeService.requireManagedSchools(principal, List.of(schoolAId, schoolBId));
        return schedule.upsertTravelTime(accessSupport.verifiedTenantId(principal, null), schoolAId, schoolBId, minutes,
                accessSupport.blankToNull(principal.userId()));
    }

    @MutationMapping
    public boolean deleteSchoolTravelTime(@Argument String schoolAId, @Argument String schoolBId) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, MANAGE);
        scopeService.requireManagedSchools(principal, List.of(schoolAId, schoolBId));
        return schedule.deleteTravelTime(accessSupport.verifiedTenantId(principal, null), schoolAId, schoolBId);
    }

    @SchemaMapping(typeName = "LcmsQuery", field = "teachingScheduleDraft")
    @CalendarRead
    public DraftResultResponse teachingScheduleDraft(@Argument String batchId) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        String tenantId = accessSupport.verifiedTenantId(principal, null);
        scopeService.requireBatch(principal, tenantId, batchId);
        return schedule.draft(tenantId, batchId);
    }

    @MutationMapping
    @CalendarCreate
    public DraftResultResponse saveTeachingScheduleDraft(@Argument TeachingScheduleDraftInput input) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "lms.schedule.create", "lms.schedule.manage", "lms.manage", "*");
        String tenantId = accessSupport.verifiedTenantId(principal, null);
        scopeService.requireManagedSchools(principal, List.of(input.schoolId()));
        if (input.batchId() != null) scopeService.requireBatch(principal, tenantId, input.batchId());
        return schedule.saveDraft(tenantId, input, accessSupport.blankToNull(principal.userId()));
    }

    @MutationMapping
    @CalendarPublish
    public BatchResponse publishTeachingScheduleBatch(@Argument String batchId, @Argument int expectedVersion) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "lms.schedule.publish", "lms.schedule.manage", "lms.manage", "*");
        String tenantId = accessSupport.verifiedTenantId(principal, null);
        scopeService.requireBatch(principal, tenantId, batchId);
        return schedule.publishBatch(tenantId, batchId, expectedVersion, accessSupport.blankToNull(principal.userId()));
    }

    @MutationMapping
    @CalendarDelete
    public BatchResponse cancelTeachingScheduleBatch(@Argument String batchId, @Argument int expectedVersion) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "lms.schedule.delete", "lms.schedule.manage", "lms.manage", "*");
        String tenantId = accessSupport.verifiedTenantId(principal, null);
        scopeService.requireBatch(principal, tenantId, batchId);
        return schedule.cancelBatch(tenantId, batchId, expectedVersion, accessSupport.blankToNull(principal.userId()));
    }

    @MutationMapping
    @CalendarUpdate
    public BatchResponse renameTeachingScheduleBatch(@Argument String batchId, @Argument String label,
            @Argument int expectedVersion) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "lms.schedule.update", "lms.schedule.manage", "lms.manage", "*");
        String tenantId = accessSupport.verifiedTenantId(principal, null);
        scopeService.requireBatch(principal, tenantId, batchId);
        return schedule.renameBatch(tenantId, batchId, label, expectedVersion);
    }

    @SchemaMapping(typeName = "LcmsQuery", field = "teachingScheduleSlotOptions")
    @CalendarRead
    public Object teachingScheduleSlotOptions(@Argument String schoolId, @Argument String batchId,
            @Argument String date, @Argument int periodNo, @Argument String classId,
            @Argument String excludeEventId) {
        throw notImplemented("teachingScheduleSlotOptions");
    }

    @SchemaMapping(typeName = "LcmsQuery", field = "previewTeachingScheduleReuse")
    @CalendarRead
    public Object previewTeachingScheduleReuse(@Argument Object input) {
        throw notImplemented("previewTeachingScheduleReuse");
    }

    @SchemaMapping(typeName = "LcmsQuery", field = "teachingScheduleOverviewSchools")
    @CalendarRead
    public Object teachingScheduleOverviewSchools(@Argument String weekStart, @Argument String search,
            @Argument String quick, @Argument int page, @Argument int size) {
        throw notImplemented("teachingScheduleOverviewSchools");
    }

    @SchemaMapping(typeName = "LcmsQuery", field = "teachingScheduleOverviewGrid")
    @CalendarRead
    public Object teachingScheduleOverviewGrid(@Argument String weekStart, @Argument List<String> schoolIds) {
        throw notImplemented("teachingScheduleOverviewGrid");
    }

    @SchemaMapping(typeName = "LcmsQuery", field = "teachingScheduleOverviewTeachers")
    @CalendarRead
    public Object teachingScheduleOverviewTeachers(@Argument String weekStart, @Argument String search,
            @Argument String quick, @Argument String sort, @Argument int page, @Argument int size) {
        throw notImplemented("teachingScheduleOverviewTeachers");
    }

    @SchemaMapping(typeName = "LcmsQuery", field = "teachingScheduleLoadSettings")
    @CalendarRead
    public Object teachingScheduleLoadSettings() {
        throw notImplemented("teachingScheduleLoadSettings");
    }

    @MutationMapping
    @CalendarCreate
    public Object reuseTeachingScheduleWeek(@Argument Object input) {
        throw notImplemented("reuseTeachingScheduleWeek");
    }

    @MutationMapping
    @CalendarUpdate
    public Object updateTeachingScheduleLoadSettings(@Argument int loadWarn, @Argument int loadMax) {
        throw notImplemented("updateTeachingScheduleLoadSettings");
    }

    private static NotImplementedException notImplemented(String operation) {
        return new NotImplementedException(CODE, operation + " is not implemented yet.");
    }
}
