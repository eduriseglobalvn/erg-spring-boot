package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.Incident;
import com.erg.ergspringboot.ams.AmsViews.IncidentInput;
import com.erg.ergspringboot.ams.AmsViews.IncidentPatch;
import com.erg.ergspringboot.ams.AssetStatus;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsIncident;
import com.erg.ergspringboot.ams.persistence.AmsIncidentRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Incident reports and their handling. Reporting the same title for the same asset while it is still open answers the
 * report that exists (a resend). While work is under way the asset counts as in repair; resolving gives it back.
 */
@Service
public class IncidentService {

    private static final String[] SEVERITIES = {"low", "medium", "high"};
    private static final String[] SOURCES = {"qr", "staff", "audit"};
    private static final String[] STATUSES = {"open", "assigned", "in_progress", "waiting_parts", "resolved"};
    private static final String RESOLVED = "resolved";
    private static final List<String> AT_WORK = List.of("in_progress", "waiting_parts");

    private final AmsIncidentRepository incidents;
    private final AmsAssetRepository assets;
    private final EducationUnitRepository schools;
    private final CodeGenerator codes;
    private final EventRecorder recorder;
    private final TaskService tasks;
    private final ActivityLog activity;
    private final AmsActors actors;
    private final Clock clock;

    IncidentService(AmsIncidentRepository incidents, AmsAssetRepository assets, EducationUnitRepository schools,
            CodeGenerator codes, EventRecorder recorder, TaskService tasks, ActivityLog activity, AmsActors actors,
            Clock clock) {
        this.incidents = incidents;
        this.assets = assets;
        this.schools = schools;
        this.codes = codes;
        this.recorder = recorder;
        this.tasks = tasks;
        this.activity = activity;
        this.actors = actors;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Incident> list(Actor actor, String status) {
        List<AmsIncident> rows = status == null || status.isBlank()
                ? incidents.findTop500ByTenantIdOrderByReportedAtDesc(actor.tenantId())
                : incidents.findTop500ByTenantIdAndStatusOrderByReportedAtDesc(actor.tenantId(), Wire.of(status, STATUSES));
        return views(actor, rows);
    }

    @Transactional(readOnly = true)
    public Incident get(Actor actor, String id) {
        return views(actor, List.of(find(actor, id))).get(0);
    }

    @Transactional
    public Incident report(Actor actor, IncidentInput in) {
        if (in == null || in.assetId() == null || in.title() == null || in.title().isBlank()) {
            throw AmsException.invalid("Cần tài sản và nội dung sự cố");
        }
        AmsAsset asset = assets.findByIdAndTenantId(in.assetId(), actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_ASSET_NOT_FOUND", "Không tìm thấy tài sản"));
        String title = AssetService.limit(in.title(), 500, "Nội dung sự cố");
        String severity = Wire.of(in.severity() == null ? "medium" : in.severity(), SEVERITIES);
        String source = Wire.of(in.source() == null ? "staff" : in.source(), SOURCES);
        var open = incidents.findFirstByTenantIdAndAssetIdAndTitleIgnoreCaseAndStatusNot(
                actor.tenantId(), asset.getId(), title, RESOLVED);
        if (open.isPresent()) return get(actor, open.get().getId());

        OffsetDateTime now = OffsetDateTime.now(clock);
        AmsIncident incident = new AmsIncident();
        incident.setTenantId(actor.tenantId());
        incident.setCode(codes.yearly(actor.tenantId(), "incident", "SC", now.atZoneSameInstant(AssetMapper.VIETNAM).getYear()));
        incident.setAssetId(asset.getId());
        incident.setTitle(title);
        incident.setSeverity(severity);
        incident.setStatus("open");
        incident.setSource(source);
        incident.setReportedAt(now);
        incident.setReporterId(actor.userId());
        incident.setReporterName(actors.nameOf(actor));
        incident.setSchoolId(asset.getSchoolId());
        incidents.save(incident);
        recorder.record(actor, asset, EventKind.INCIDENT, "Báo sự cố: " + title, incident.getCode());
        tasks.open(actor, "incident", title + " · " + asset.getCode(), asset.getSchoolId(), now.plusDays(1), incident.getId());
        activity.record(actor, "incident.report", "incident", incident.getId(), "Báo sự cố " + incident.getCode());
        return get(actor, incident.getId());
    }

    @Transactional
    public Incident patch(Actor actor, String id, IncidentPatch p) {
        AmsIncident incident = find(actor, id);
        AmsAsset asset = assets.findForUpdate(incident.getAssetId(), actor.tenantId()).orElseThrow();
        String status = p.status() == null ? null : Wire.of(p.status(), STATUSES);
        // A repair cost is money: only who may edit costs enters it, the technician closing the incident does not.
        if (p.repairCost() != null) {
            AssetService.requireFinance(actor);
            if (p.repairCost() < 0) throw AmsException.invalid("Chi phí sửa không được âm");
        }
        if (RESOLVED.equals(incident.getStatus())) {
            if (status != null && !RESOLVED.equals(status)) {
                throw AmsException.conflict("AMS_INCIDENT_CLOSED", "Sự cố đã xử lý xong, hãy báo sự cố mới");
            }
            // The cost is often known after the technician closed the incident, so it can still be entered then.
            if (p.repairCost() != null && !p.repairCost().equals(incident.getRepairCost())) {
                incident.setRepairCost(p.repairCost());
                incidents.save(incident);
                activity.record(actor, "incident.cost", "incident", id, "Ghi chi phí sửa " + asset.getCode());
            }
            return get(actor, id);
        }
        if (p.severity() != null) incident.setSeverity(Wire.of(p.severity(), SEVERITIES));
        if (p.repairCost() != null) incident.setRepairCost(p.repairCost());
        if (p.resolution() != null) {
            incident.setResolution(AssetService.blankToNull(AssetService.limit(p.resolution(), 1000, "Cách xử lý")));
        }
        if (p.assigneeName() != null) {
            incident.setAssigneeName(AssetService.blankToNull(AssetService.limit(p.assigneeName(), 255, "Người xử lý")));
            if (incident.getAssigneeName() != null && status == null && "open".equals(incident.getStatus())) status = "assigned";
        }
        if (status != null) {
            incident.setStatus(status);
            if ("in_progress".equals(status) || "waiting_parts".equals(status)) {
                if (AssetStatus.DEPLOYED.wire().equals(asset.getStatus()) || AssetStatus.IN_STOCK.wire().equals(asset.getStatus())) {
                    asset.setStatus(AssetStatus.IN_REPAIR.wire());
                    assets.save(asset);
                }
            } else if (RESOLVED.equals(status)) {
                incident.setResolvedAt(OffsetDateTime.now(clock));
                // Another incident still being worked on keeps the machine in repair.
                boolean othersAtWork = incidents.findByTenantIdAndAssetIdAndStatusIn(actor.tenantId(), asset.getId(),
                        AT_WORK).stream().anyMatch(other -> !other.getId().equals(incident.getId()));
                if (AssetStatus.IN_REPAIR.wire().equals(asset.getStatus()) && !othersAtWork) {
                    asset.setStatus((asset.getSchoolId() == null ? AssetStatus.IN_STOCK : AssetStatus.DEPLOYED).wire());
                    assets.save(asset);
                }
                recorder.record(actor, asset, EventKind.REPAIRED, "Đã xử lý sự cố: " + incident.getTitle(), incident.getCode());
                tasks.close(actor.tenantId(), "incident", incident.getId());
            }
        }
        incidents.save(incident);
        activity.record(actor, "incident.update", "incident", id, "Cập nhật sự cố " + incident.getCode());
        return get(actor, id);
    }

    private List<Incident> views(Actor actor, List<AmsIncident> rows) {
        if (rows.isEmpty()) return List.of();
        Map<String, AmsAsset> byId = assets.findByTenantIdAndIdIn(actor.tenantId(),
                rows.stream().map(AmsIncident::getAssetId).distinct().toList()).stream()
                .collect(Collectors.toMap(AmsAsset::getId, a -> a));
        Map<String, String> schoolNames = new HashMap<>();
        schools.findByTenantIdOrderByNameAsc(actor.tenantId()).forEach(s -> schoolNames.put(s.getId(), s.getName()));
        return rows.stream().map(i -> {
            AmsAsset a = byId.get(i.getAssetId());
            // An incident from before the school was stored answers with where the machine is now, id and name alike.
            String schoolId = i.getSchoolId() != null || a == null ? i.getSchoolId() : a.getSchoolId();
            return new Incident(i.getId(), i.getCode(), i.getAssetId(), a == null ? null : a.getCode(),
                    schoolNames.get(schoolId),
                    i.getTitle(), i.getSeverity(), i.getStatus(), i.getReportedAt(), i.getReporterName(),
                    i.getAssigneeName(), i.getSource(), schoolId, i.getResolvedAt(), i.getResolution(),
                    actor.costRead() ? i.getRepairCost() : null);
        }).toList();
    }

    private AmsIncident find(Actor actor, String id) {
        return incidents.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_INCIDENT_NOT_FOUND", "Không tìm thấy sự cố"));
    }
}
