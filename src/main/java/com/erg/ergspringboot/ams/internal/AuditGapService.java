package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.AuditLostInput;
import com.erg.ergspringboot.ams.AmsViews.AuditMissing;
import com.erg.ergspringboot.ams.AssetStatus;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsAuditRound;
import com.erg.ergspringboot.ams.persistence.AmsAuditRoundRepository;
import com.erg.ergspringboot.ams.persistence.AmsAuditScan;
import com.erg.ergspringboot.ams.persistence.AmsAuditScanRepository;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsMovementItemRepository;
import com.erg.ergspringboot.ams.persistence.AmsRoom;
import com.erg.ergspringboot.ams.persistence.AmsRoomRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a stocktaking round has not seen: the machines booked at the school (deployed or in repair) with no "found" scan
 * in the round. While the round runs this is the list still to scan; once it is done these are the missing machines,
 * and they can be written off as lost from here. The list is read from where the machines are booked now, so a machine
 * that left the school after the round is no longer on it.
 */
@Service
public class AuditGapService {
    private static final List<String> EXPECTED_STATUSES = List.of("deployed", "in_repair");

    private final AmsAuditRoundRepository rounds;
    private final AmsAuditScanRepository scans;
    private final AmsAssetRepository assets;
    private final AmsRoomRepository rooms;
    private final AmsCategoryRepository categories;
    private final AmsMovementItemRepository movementItems;
    private final EventRecorder recorder;
    private final ActivityLog activity;
    private final Clock clock;

    AuditGapService(AmsAuditRoundRepository rounds, AmsAuditScanRepository scans, AmsAssetRepository assets,
            AmsRoomRepository rooms, AmsCategoryRepository categories, AmsMovementItemRepository movementItems,
            EventRecorder recorder, ActivityLog activity, Clock clock) {
        this.rounds = rounds;
        this.scans = scans;
        this.assets = assets;
        this.rooms = rooms;
        this.categories = categories;
        this.movementItems = movementItems;
        this.recorder = recorder;
        this.activity = activity;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AuditMissing> missing(Actor actor, String roundId) {
        return views(actor, unseen(actor, find(actor, roundId)));
    }

    /** Writes machines the finished round did not find off as lost. A machine already lost is left as it is. */
    @Transactional
    public List<AuditMissing> markLost(Actor actor, String roundId, AuditLostInput in) {
        AmsAuditRound round = find(actor, roundId);
        if (in == null || in.assetIds() == null || in.assetIds().isEmpty()) throw AmsException.invalid("Chọn ít nhất một thiết bị");
        if (!"done".equals(round.getStatus())) {
            throw AmsException.conflict("AMS_AUDIT_ROUND_OPEN", "Kết thúc đợt kiểm kê trước khi ghi mất thiết bị");
        }
        Set<String> wanted = new HashSet<>(in.assetIds());
        List<AmsAsset> chosen = unseen(actor, round).stream().filter(a -> wanted.contains(a.getId())).toList();
        if (chosen.size() != wanted.size()) {
            throw AmsException.conflict("AMS_AUDIT_NOT_MISSING", "Có thiết bị không nằm trong danh sách thiếu của đợt kiểm kê này");
        }
        if (!movementItems.findAssetIdsInOpenMovements(actor.tenantId(), wanted).isEmpty()) {
            throw AmsException.conflict("AMS_ASSET_IN_MOVEMENT", "Có thiết bị đang nằm trong một phiếu chưa hoàn tất");
        }
        LocalDate today = LocalDate.now(clock.withZone(AssetMapper.VIETNAM));
        for (AmsAsset asset : chosen) {
            asset.setStatus(AssetStatus.LOST.wire());
            asset.setSeatNo(null);
            Books.syncDisposal(asset, today);
        }
        assets.saveAll(chosen);
        recorder.recordAll(actor, chosen, EventKind.EDITED, "Kiểm kê thiếu, ghi mất: " + round.getCode(), round.getCode());
        activity.record(actor, "audit.mark_lost", "audit_round", roundId,
                "Ghi mất " + chosen.size() + " thiết bị sau đợt kiểm kê " + round.getCode());
        return views(actor, unseen(actor, round));
    }

    private List<AmsAsset> unseen(Actor actor, AmsAuditRound round) {
        Set<String> seen = scans.findByTenantIdAndRoundId(actor.tenantId(), round.getId()).stream()
                .filter(s -> "found".equals(s.getOutcome())).map(AmsAuditScan::getAssetId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return assets.findByTenantIdAndSchoolIdAndStatusIn(actor.tenantId(), round.getSchoolId(), EXPECTED_STATUSES).stream()
                .filter(a -> !seen.contains(a.getId())).sorted(Comparator.comparing(AmsAsset::getCode)).toList();
    }

    private List<AuditMissing> views(Actor actor, List<AmsAsset> rows) {
        if (rows.isEmpty()) return List.of();
        Map<String, String> roomNames = rooms.findByTenantIdAndIdIn(actor.tenantId(),
                rows.stream().map(AmsAsset::getRoomId).filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(AmsRoom::getId, AmsRoom::getName));
        Map<String, String> categoryNames = categories.findByTenantIdOrderByCodeAsc(actor.tenantId()).stream()
                .collect(Collectors.toMap(AmsCategory::getId, AmsCategory::getName));
        return rows.stream().map(a -> new AuditMissing(a.getId(), a.getCode(), categoryNames.get(a.getCategoryId()),
                a.getModel(), a.getSerial(), a.getRoomId(), roomNames.get(a.getRoomId()), a.getSeatNo(), a.getStatus())).toList();
    }

    private AmsAuditRound find(Actor actor, String id) {
        return rounds.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_AUDIT_ROUND_NOT_FOUND", "Không tìm thấy đợt kiểm kê"));
    }
}
