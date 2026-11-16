package com.erg.ergspringboot.calendar;

import com.erg.ergspringboot.calendar.internal.batch.CalendarBatchLifecycleUseCase;
import com.erg.ergspringboot.calendar.internal.schedule.PeriodTemplateService;
import com.erg.ergspringboot.calendar.internal.schedule.PeriodTemplateService.PeriodSlot;
import com.erg.ergspringboot.calendar.internal.schedule.TeachingScheduleDraftService;
import com.erg.ergspringboot.calendar.internal.schedule.TravelTimeService;
import com.erg.ergspringboot.calendar.internal.schedule.TravelTimeService.School;
import com.erg.ergspringboot.calendar.internal.schedule.TravelTimeService.TravelTime;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.BatchResponse;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.DraftResultResponse;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.PeriodSlotResponse;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.PeriodTemplateResponse;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.SchoolRowResponse;
import com.erg.ergspringboot.calendar.TeachingScheduleResponses.SchoolTravelTimeResponse;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

/** Public facade of the teaching schedule v2 use cases; controllers talk to this, never to calendar.internal. */
@Service
public class TeachingScheduleOperations {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final PeriodTemplateService templates;
    private final TravelTimeService travelTimes;
    private final TeachingScheduleDraftService drafts;
    private final CalendarBatchLifecycleUseCase lifecycle;

    public TeachingScheduleOperations(PeriodTemplateService templates, TravelTimeService travelTimes,
            TeachingScheduleDraftService drafts, CalendarBatchLifecycleUseCase lifecycle) {
        this.templates = templates;
        this.travelTimes = travelTimes;
        this.drafts = drafts;
        this.lifecycle = lifecycle;
    }

    public DraftResultResponse draft(String tenantId, String batchId) {
        return drafts.draft(tenantId, batchId);
    }

    @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true)
    public DraftResultResponse saveDraft(String tenantId, TeachingScheduleDraftInput input, String actorId) {
        return drafts.saveDraft(tenantId, input, actorId);
    }

    @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true)
    public BatchResponse publishBatch(String tenantId, String batchId, int expectedVersion, String actorId) {
        return lifecycle.publishBatch(tenantId, batchId, expectedVersion, actorId);
    }

    @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true)
    public BatchResponse cancelBatch(String tenantId, String batchId, int expectedVersion, String actorId) {
        return lifecycle.cancelBatch(tenantId, batchId, expectedVersion, actorId);
    }

    @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true)
    public BatchResponse renameBatch(String tenantId, String batchId, String label, int expectedVersion) {
        return lifecycle.renameBatch(tenantId, batchId, label, expectedVersion);
    }

    public List<PeriodTemplateResponse> periodTemplates(String tenantId) {
        return templates.list(tenantId).stream().map(TeachingScheduleOperations::toResponse).toList();
    }

    public List<SchoolTravelTimeResponse> travelTimes(String tenantId, String search, int page, int size) {
        return travelTimes.list(tenantId, search, page, size).stream().map(TeachingScheduleOperations::toResponse).toList();
    }

    public SchoolTravelTimeResponse upsertTravelTime(String tenantId, String schoolA, String schoolB, int minutes,
            String actorId) {
        return toResponse(travelTimes.upsert(tenantId, schoolA, schoolB, minutes, actorId));
    }

    public boolean deleteTravelTime(String tenantId, String schoolA, String schoolB) {
        return travelTimes.delete(tenantId, schoolA, schoolB);
    }

    private static PeriodTemplateResponse toResponse(PeriodTemplateService.PeriodTemplate template) {
        return new PeriodTemplateResponse(template.id(), template.name(), template.periodsPerDay(),
                template.slots().stream().map(TeachingScheduleOperations::toResponse).toList());
    }

    private static PeriodSlotResponse toResponse(PeriodSlot slot) {
        return new PeriodSlotResponse(slot.periodNo(), slot.session(),
                slot.start() == null ? null : slot.start().format(HH_MM),
                slot.end() == null ? null : slot.end().format(HH_MM));
    }

    private static SchoolTravelTimeResponse toResponse(TravelTime travel) {
        return new SchoolTravelTimeResponse(row(travel.schoolA()), row(travel.schoolB()), travel.minutes(),
                travel.updatedAt() == null ? null : travel.updatedAt().toString());
    }

    // Overview counters belong to the weekly overview query (B8); a settings row has none.
    private static SchoolRowResponse row(School school) {
        return new SchoolRowResponse(school.id(), school.name(), school.shortName(), 0, false, 0);
    }
}
