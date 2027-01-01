package com.erg.ergspringboot.ams;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Request/response shapes of {@code /api/v1/ams}. Field names, enum spellings (lower_snake) and page shape are the
 * portal's contract (erg-system {@code ams-types.ts}); money is whole VND and {@code null} without the right to read costs.
 */
public final class AmsViews {

    private AmsViews() {}

    public record Category(String id, String code, String name, int depreciationMonths) {}

    public record Asset(
            String id, String code, String qrToken, String categoryId, String categoryName, String model,
            String serial, String boardUuid, String status, String ownership,
            String schoolId, String schoolName, String roomId, String roomName, Integer seatNo,
            String contractId, String contractCode, String lotId, String lotCode, String ownerUserName,
            LocalDate purchaseDate, LocalDate acceptanceDate, Long cost, Long bookValue, LocalDate warrantyUntil,
            String labelState, String note, List<Accessory> accessories, LocalDate disposedOn,
            Integer depreciationMonths, String ownerUserId) {}

    /** A staff account a machine can be held or borrowed by. */
    public record StaffRef(String id, String fullName, String jobTitle) {}

    public record Accessory(String kind, String serial) {}

    public record AssetEvent(
            String id, String assetId, OffsetDateTime at, String kind, String title, String actorName, String refCode) {}

    public record Page<T>(List<T> items, long total, int page, int size) {}

    /** {@code cost}: what was paid for the assets still on the books; null like {@code bookValue} without the right. */
    public record Dashboard(
            long assetTotal, long deployed, long inStock, long inRepair, Long bookValue, long openIncidents,
            long schoolsOnboarded, long schoolsTotal, List<AssetEvent> recentEvents, Long cost) {}

    /** The line is both what a lot is created from and how it reads back. */
    public record LotLine(String categoryId, String model, Integer quantity, Long unitCost, Integer warrantyMonths) {}

    public record Lot(
            String id, String code, String supplier, String invoiceNo, LocalDate purchaseDate, int lineCount,
            Long totalCost, List<LotLine> lines) {}

    public record PrintJob(
            String id, String code, String title, int labelCount, OffsetDateTime printedAt, int pairedCount,
            int damagedCount, String order) {}

    public record CaptureRow(
            String hostName, String serial, String boardUuid, String model, String assetCode, Integer seatNo,
            String result) {}

    public record CaptureSession(
            String id, String code, String schoolName, String roomName, OffsetDateTime expiresAt,
            List<CaptureRow> rows) {}

    /** What the public QR page shows: enough to recognise the machine, nothing about money, people or location detail. */
    public record PublicAsset(String code, String categoryName, String model, String status, String schoolName) {}

    public record PhotoView(String id, String url, OffsetDateTime createdAt) {}

    public record CreateBlankLabels(int count) {}

    public record BlankLabelBatch(String batchCode, List<String> tokens) {}

    /** {@code state}: linked (an asset owns the token), blank (printed, not yet used) or unknown. */
    public record LabelLookup(String state, String assetId, String assetCode) {}

    public record AccessoryInput(String kind, String serial) {}

    public record AssetFromLabel(
            String categoryId, String model, String serial, String schoolId, String roomId, Integer seatNo,
            String status, List<AccessoryInput> accessories) {}

    public record OnboardResult(int created, int skipped) {}

    // ---- commands ----

    /** {@code warranty}: active, expiring (within 90 days), expired or none. */
    public record AssetFilter(
            String q, String status, String categoryId, String schoolId, String roomId, String lotId,
            String ownership, String warranty, Integer page, Integer size) {}

    /** Null means unchanged; a blank string clears a text field. Location changes only through movements. */
    /** A field left out stays as it is; {@code clear} names the ones to empty (dates, months, cost). */
    public record AssetPatch(
            String model, String serial, String boardUuid, String status, String ownership, String ownerUserName,
            String contractId, LocalDate purchaseDate, LocalDate acceptanceDate, Long cost,
            Integer depreciationMonths, LocalDate warrantyUntil, String note, String ownerUserId, List<String> clear) {}

    public record BulkChanges(
            String ownership, String contractId, String ownerUserName, LocalDate warrantyUntil, Long cost, String note,
            Integer depreciationMonths, String ownerUserId) {}

    public record BulkUpdate(List<String> assetIds, BulkChanges changes) {}

    public record CreateLot(String supplier, String invoiceNo, LocalDate purchaseDate, List<LotLine> lines) {}

    /** {@code assetCode} is the printed code, or the QR token when that is what the scanner read. */
    public record PairLabel(String assetCode, String serial) {}

    public record CreatePrintJob(String title, List<String> assetIds, String order) {}

    public record CreateCaptureSession(String schoolId, String roomId) {}

    public record CaptureRowInput(String hostName, String serial, String boardUuid, String model, Integer seatNo) {}

    public record OnboardRow(String model, String serial, Long cost, String categoryId, Integer seatNo) {}

    public record Onboard(String schoolId, String roomId, LocalDate handoverDate, List<OnboardRow> rows) {}

    // ---- schools, rooms, contracts ----

    /** {@code onboardState}: not_started, in_book, labelling, reconciled. Money is null without the right to read costs. */
    public record School(
            String id, String name, String address, int roomCount, long assetCount, Long bookValue, int contractCount,
            long openIncidents, String onboardState, Long cost, Long monthlyFee) {}

    /** {@code state}: ok, warn (label not paired or no serial), error (in repair, lost or open incident), empty. */
    public record Seat(int seatNo, List<String> assetIds, String state) {}

    public record Room(String id, String schoolId, String name, int seatCount, int rows, int cols, List<Seat> seats) {}

    /** Create needs a name; on edit a null field stays as it is. */
    public record RoomInput(String name, Integer seatCount, Integer rows, Integer cols) {}

    /** {@code documentUrl}/{@code documentName} are additive: the scanned contract on Google Drive, when uploaded. */
    public record Contract(
            String id, String code, String kind, String schoolId, String schoolName, LocalDate startDate,
            LocalDate endDate, long assetCount, Long monthlyFee, String status, String documentUrl,
            String documentName, Long assetCost, Long assetBookValue) {}

    /** Create needs kind, schoolId and startDate; on edit a null field stays as it is. */
    /** On an update a field left out stays as it is; {@code clear} names the ones to empty (endDate, monthlyFee). */
    public record ContractInput(
            String kind, String schoolId, LocalDate startDate, LocalDate endDate, Long monthlyFee, String status,
            List<String> clear) {}

    // ---- movements ----

    /** {@code signatureUrl} (five minute link) is only filled on the single-movement read. */
    public record Movement(
            String id, String code, String kind, String status, String fromLabel, String toLabel, String schoolId,
            int assetCount, OffsetDateTime createdAt, String createdByName, String minutesId, String signatureUrl) {}

    /**
     * {@code toUserId} is the staff account that borrows (a lend); {@code toName} a borrower without an account;
     * {@code roomId} the room a handover or transfer lands in.
     */
    public record MovementInput(
            String kind, String schoolId, List<String> assetIds, String contractId, String roomId, String note,
            String toName, String toUserId) {}

    public record MovementStatusChange(String status) {}

    public record Minutes(
            String id, String code, String movementId, String title, OffsetDateTime signedAt, String signerName,
            String fileUrl) {}

    // ---- incidents, audits, tasks ----

    /** {@code repairCost} is null without the right to read costs. {@code schoolId}: where it was reported. */
    public record Incident(
            String id, String code, String assetId, String assetCode, String schoolName, String title, String severity,
            String status, OffsetDateTime reportedAt, String reporterName, String assigneeName, String source,
            String schoolId, OffsetDateTime resolvedAt, String resolution, Long repairCost) {}

    /** {@code photoCount} is accepted for the portal but photos of incidents are not stored. {@code source} defaults to staff. */
    public record IncidentInput(String assetId, String title, String severity, Integer photoCount, String source) {}

    /** {@code repairCost} (whole VND) and {@code resolution} may be sent with any step, usually with resolved. */
    public record IncidentPatch(String status, String assigneeName, String severity, Long repairCost, String resolution) {}

    public record AuditRound(
            String id, String code, String schoolId, String schoolName, String status, int expected, int found,
            int missing, int extra, LocalDate dueDate) {}

    public record AuditRoundInput(String schoolId, LocalDate dueDate) {}

    public record AuditScanInput(String roundId, String roomId, String assetCode) {}

    /** A machine booked at the school that the round has not scanned. */
    public record AuditMissing(
            String assetId, String code, String categoryName, String model, String serial, String roomId,
            String roomName, Integer seatNo, String status) {}

    public record AuditLostInput(List<String> assetIds) {}

    public record Task(
            String id, String kind, String title, String schoolName, OffsetDateTime dueAt, String status, String refId) {}

    public record TaskPatch(String status) {}

    // ---- finance and admin ----

    /** Create needs all three; on edit a null field stays as it is and the code never changes. */
    public record CategoryInput(String code, String name, Integer depreciationMonths) {}

    /** Sums of one group of assets: {@code uncostedCount} have no price yet, so the money misses them. */
    public record InvestmentLine(
            long assetCount, long uncostedCount, long cost, long accumulated, long bookValue, long repairCost) {}

    /** {@code monthlyFee}: the school's running contracts. {@code paybackMonths}: cost / fee, null without a fee. */
    public record SchoolInvestment(
            String schoolId, String schoolName, InvestmentLine figures, long monthlyFee, Integer paybackMonths,
            int contractCount) {}

    public record CategoryInvestment(String categoryId, String categoryName, InvestmentLine figures) {}

    /** Everything bought in a year, including what was lost, retired or sold since. */
    public record YearInvestment(int year, long assetCount, long cost) {}

    /**
     * {@code total}: the assets still ours. {@code stock}: those of them at no school. {@code disposed}: lost,
     * retired or sold, with the value written off in {@code bookValue}.
     */
    public record Investment(
            InvestmentLine total, InvestmentLine stock, InvestmentLine disposed, long monthlyFee,
            List<SchoolInvestment> schools, List<CategoryInvestment> categories, List<YearInvestment> years) {}

    public record DepreciationRow(
            String assetId, String assetCode, String categoryName, long cost, long monthly, long accumulated,
            long bookValue, String schoolName) {}

    public record DepreciationSummary(
            String period, boolean closed, long totalCost, long accumulated, long bookValue, long thisMonth) {}

    public record DepreciationReport(DepreciationSummary summary, List<DepreciationRow> rows) {}

    public record SheetLink(
            String id, String title, String url, List<String> tabs, OffsetDateTime lastRunAt, String lastStatus,
            String schedule) {}

    public record SheetLinkInput(String title, String url, List<String> tabs, String schedule) {}

    /** {@code role}: admin, manager or it_staff. {@code schoolNames} stays empty: users are not scoped to schools yet. */
    public record RoleUser(String id, String name, String email, String role, List<String> schoolNames) {}

    public record ActivityEntry(
            String id, OffsetDateTime at, String actorId, String actorName, String action, String targetType,
            String targetId, String summary) {}

    public record ActivityPage(List<ActivityEntry> items, long total) {}
}
