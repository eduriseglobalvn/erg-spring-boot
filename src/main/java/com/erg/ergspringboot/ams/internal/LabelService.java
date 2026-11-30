package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.CreatePrintJob;
import com.erg.ergspringboot.ams.AmsViews.PairLabel;
import com.erg.ergspringboot.ams.AmsViews.PrintJob;
import com.erg.ergspringboot.ams.EventKind;
import com.erg.ergspringboot.ams.LabelState;
import com.erg.ergspringboot.ams.PrintOrder;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsPrintJob;
import com.erg.ergspringboot.ams.persistence.AmsPrintJobItem;
import com.erg.ergspringboot.ams.persistence.AmsPrintJobItemRepository;
import com.erg.ergspringboot.ams.persistence.AmsPrintJobRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** QR label print jobs and pairing a printed label with the serial of the machine it was stuck on. */
@Service
public class LabelService {

    static final int MAX_LABELS = 500;

    private final AmsAssetRepository assets;
    private final AmsPrintJobRepository jobs;
    private final AmsPrintJobItemRepository items;
    private final CodeGenerator codes;
    private final EventRecorder recorder;
    private final ActivityLog activity;
    private final Clock clock;

    LabelService(AmsAssetRepository assets, AmsPrintJobRepository jobs, AmsPrintJobItemRepository items,
            CodeGenerator codes, EventRecorder recorder, ActivityLog activity, Clock clock) {
        this.assets = assets;
        this.jobs = jobs;
        this.items = items;
        this.codes = codes;
        this.recorder = recorder;
        this.activity = activity;
        this.clock = clock;
    }

    /** Idempotent: pairing the same label with the same serial again changes nothing and adds no history. */
    @Transactional
    public void pair(Actor actor, PairLabel command) {
        if (command == null || blank(command.assetCode()) || blank(command.serial())) {
            throw AmsException.invalid("Cần mã tài sản và serial");
        }
        String serial = AssetService.limit(command.serial(), 128, "Serial");
        String ref = command.assetCode().trim();
        AmsAsset asset = assets.findByTenantIdAndCode(actor.tenantId(), ref.toUpperCase(Locale.ROOT))
                .or(() -> assets.findByTenantIdAndQrToken(actor.tenantId(), ref))
                .orElseThrow(() -> AmsException.notFound("AMS_ASSET_NOT_FOUND", "Không tìm thấy tài sản"));
        if (asset.getSerial() != null && !asset.getSerial().equalsIgnoreCase(serial)) {
            throw AmsException.conflict("AMS_SERIAL_MISMATCH", "Tài sản đã có serial khác: " + asset.getSerial());
        }
        if (asset.getSerial() == null) {
            assets.findByTenantIdAndSerialIgnoreCase(actor.tenantId(), serial).filter(o -> !o.getId().equals(asset.getId()))
                    .ifPresent(o -> {
                        throw AmsException.conflict("AMS_SERIAL_DUPLICATE", "Serial đã gắn với tài sản " + o.getCode());
                    });
            asset.setSerial(serial);
        }
        List<AmsPrintJobItem> open = items.findByTenantIdAndAssetIdAndState(actor.tenantId(), asset.getId(), "pending");
        boolean already = LabelState.PAIRED.wire().equals(asset.getLabelState());
        if (already && open.isEmpty()) return;
        asset.setLabelState(LabelState.PAIRED.wire());
        assets.save(asset);
        String jobCode = null;
        for (AmsPrintJobItem item : open) {
            item.setState("paired");
            jobCode = jobs.findById(item.getJobId()).map(AmsPrintJob::getCode).orElse(jobCode);
        }
        items.saveAll(open);
        if (!already) {
            recorder.record(actor, asset, EventKind.LABEL_PAIRED, "Ghép tem với serial " + serial, jobCode);
            activity.record(actor, "label.pair", "asset", asset.getId(), "Ghép tem " + asset.getCode());
        }
    }

    @Transactional
    public PrintJob createJob(Actor actor, CreatePrintJob command) {
        if (command == null || command.assetIds() == null || command.assetIds().isEmpty()) {
            throw AmsException.invalid("Cần chọn tài sản để in tem");
        }
        Set<String> ids = new LinkedHashSet<>(command.assetIds());
        if (ids.size() > MAX_LABELS) throw AmsException.invalid("Tối đa " + MAX_LABELS + " tem mỗi lượt in");
        List<AmsAsset> found = assets.findByTenantIdAndIdIn(actor.tenantId(), ids);
        if (found.size() != ids.size()) {
            throw AmsException.notFound("AMS_ASSET_NOT_FOUND", "Có tài sản không tồn tại trong danh sách chọn");
        }
        PrintOrder order = command.order() == null ? PrintOrder.CODE : PrintOrder.parse(command.order());
        OffsetDateTime now = OffsetDateTime.now(clock);
        AmsPrintJob job = new AmsPrintJob();
        job.setTenantId(actor.tenantId());
        job.setCode(codes.yearly(actor.tenantId(), "print", "IT", now.getYear()));
        job.setTitle(blank(command.title()) ? "In " + found.size() + " tem" : AssetService.limit(command.title(), 255, "Tiêu đề"));
        job.setPrintOrder(order.wire());
        job.setPrintedAt(now);
        job.setCreatedBy(actor.userId());
        jobs.save(job);
        List<AmsPrintJobItem> rows = found.stream().map(a -> {
            AmsPrintJobItem item = new AmsPrintJobItem();
            item.setTenantId(actor.tenantId());
            item.setJobId(job.getId());
            item.setAssetId(a.getId());
            item.setState(LabelState.PAIRED.wire().equals(a.getLabelState()) ? "paired" : "pending");
            if (LabelState.NONE.wire().equals(a.getLabelState())) a.setLabelState(LabelState.PRINTED.wire());
            return item;
        }).toList();
        items.saveAll(rows);
        assets.saveAll(found);
        activity.record(actor, "label.print", "print_job", job.getId(), "In " + rows.size() + " tem (" + job.getCode() + ")");
        return view(job, counts(actor).getOrDefault(job.getId(), Map.of()), rows.size());
    }

    @Transactional(readOnly = true)
    public List<PrintJob> list(Actor actor) {
        Map<String, Map<String, Integer>> counts = counts(actor);
        return jobs.findByTenantIdOrderByCreatedAtDesc(actor.tenantId()).stream()
                .map(j -> view(j, counts.getOrDefault(j.getId(), Map.of()), counts.getOrDefault(j.getId(), Map.of())
                        .values().stream().mapToInt(Integer::intValue).sum())).toList();
    }

    @Transactional(readOnly = true)
    public PrintJob get(Actor actor, String id) {
        AmsPrintJob job = jobs.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_PRINT_JOB_NOT_FOUND", "Không tìm thấy lượt in"));
        Map<String, Integer> byState = counts(actor).getOrDefault(id, Map.of());
        return view(job, byState, byState.values().stream().mapToInt(Integer::intValue).sum());
    }

    private Map<String, Map<String, Integer>> counts(Actor actor) {
        Map<String, Map<String, Integer>> result = new HashMap<>();
        for (Object[] row : items.countByJobAndState(actor.tenantId())) {
            result.computeIfAbsent((String) row[0], k -> new HashMap<>()).put((String) row[1], ((Number) row[2]).intValue());
        }
        return result;
    }

    private static PrintJob view(AmsPrintJob job, Map<String, Integer> byState, int labels) {
        return new PrintJob(job.getId(), job.getCode(), job.getTitle(), labels, job.getPrintedAt(),
                byState.getOrDefault("paired", 0), byState.getOrDefault("damaged", 0), job.getPrintOrder());
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
