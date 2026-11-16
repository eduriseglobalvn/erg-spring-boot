package com.erg.ergspringboot.calendar;

import java.util.List;

/** GraphQL shapes of the teaching schedule v2 contract (KE_HOACH_LICH_DAY.md 4.2). Strings carry ISO dates/times. */
public final class TeachingScheduleResponses {

    private TeachingScheduleResponses() {
    }

    public record PeriodSlotResponse(int periodNo, String session, String startTime, String endTime) {}

    public record PeriodTemplateResponse(String id, String name, int periodsPerDay, List<PeriodSlotResponse> slots) {}

    public record SchoolRowResponse(String schoolId, String schoolName, String schoolShortName,
            int conflictCount, boolean hasDraft, int periodCount) {}

    public record SchoolTravelTimeResponse(SchoolRowResponse schoolA, SchoolRowResponse schoolB, int minutes,
            String updatedAt) {}

    public record SideResponse(String eventId, String teacherId, String teacherName, String classId, String className,
            String roomId, String roomName, String schoolId, String schoolName, String schoolShortName,
            String subjectName, String batchId, String batchLabel, String batchStatus, String createdByName,
            String createdByRole, String createdAt, Integer periodNo, String startTime, String endTime) {}

    public record TravelGapResponse(String fromSchoolId, String fromSchoolShortName, String fromSchoolName,
            String toSchoolId, String toSchoolShortName, String toSchoolName, String previousEndTime, int gapMinutes,
            int requiredMinutes) {}

    public record FixSuggestionResponse(String kind, String targetEventId, String targetClientRowId,
            String targetClassName, String teacherId, String teacherName, String roomId, String roomName,
            String reason) {}

    public record LeaveInfoResponse(String fromDate, String toDate, String part) {}

    public record ConflictDetailResponse(String id, String kind, String severity, String clientRowId, int weekday,
            int periodNo, String startTime, String endTime, String firstDate, int affectedWeeks, int totalWeeks,
            SideResponse mine, SideResponse other, TravelGapResponse travel, LeaveInfoResponse leave,
            FixSuggestionResponse fix, String message) {}

    /** TeachingScheduleBatch of the contract; {@code version} is the optimistic-lock value clients echo back. */
    public record BatchResponse(String id, String schoolId, String label, String status, int version,
            String periodTemplateId, String applyFrom, Integer repeatWeeks, String publishedAt, int affectedEventCount) {}

    public record RowIdPairResponse(String clientRowId, String eventId) {}

    /** {@code accessChanges} stays empty until the access preview (B5) fills it. */
    public record DraftResultResponse(BatchResponse batch, int version, String savedAt, List<RowIdPairResponse> rowIdMap,
            List<ConflictDetailResponse> conflicts, List<Object> accessChanges) {}
}
