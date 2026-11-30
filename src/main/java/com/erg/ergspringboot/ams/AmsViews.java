package com.erg.ergspringboot.ams;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Request/response shapes of {@code /api/v1/ams}. Field names, enum spellings (lower_snake) and page shape are the
 * portal's contract (erg-system {@code ams-types.ts}); money is whole VND and {@code null} without {@code ams.finance}.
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
            String labelState, String note) {}

    public record AssetEvent(
            String id, String assetId, OffsetDateTime at, String kind, String title, String actorName, String refCode) {}

    public record Page<T>(List<T> items, long total, int page, int size) {}

    public record Dashboard(
            long assetTotal, long deployed, long inStock, long inRepair, Long bookValue, long openIncidents,
            long schoolsOnboarded, long schoolsTotal, List<AssetEvent> recentEvents) {}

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

    public record OnboardResult(int created, int skipped) {}

    // ---- commands ----

    /** {@code warranty}: active, expiring (within 90 days), expired or none. */
    public record AssetFilter(
            String q, String status, String categoryId, String schoolId, String roomId, String lotId,
            String ownership, String warranty, Integer page, Integer size) {}

    /** Null means unchanged; a blank string clears a text field. Location changes only through movements. */
    public record AssetPatch(
            String model, String serial, String boardUuid, String status, String ownership, String ownerUserName,
            String contractId, LocalDate purchaseDate, LocalDate acceptanceDate, Long cost,
            Integer depreciationMonths, LocalDate warrantyUntil, String note) {}

    public record BulkChanges(
            String ownership, String contractId, String ownerUserName, LocalDate warrantyUntil, Long cost, String note,
            Integer depreciationMonths) {}

    public record BulkUpdate(List<String> assetIds, BulkChanges changes) {}

    public record CreateLot(String supplier, String invoiceNo, LocalDate purchaseDate, List<LotLine> lines) {}

    /** {@code assetCode} is the printed code, or the QR token when that is what the scanner read. */
    public record PairLabel(String assetCode, String serial) {}

    public record CreatePrintJob(String title, List<String> assetIds, String order) {}

    public record CreateCaptureSession(String schoolId, String roomId) {}

    public record CaptureRowInput(String hostName, String serial, String boardUuid, String model, Integer seatNo) {}

    public record OnboardRow(String model, String serial, Long cost, String categoryId, Integer seatNo) {}

    public record Onboard(String schoolId, String roomId, LocalDate handoverDate, List<OnboardRow> rows) {}
}
