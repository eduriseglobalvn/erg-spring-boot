package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.Contract;
import com.erg.ergspringboot.ams.AmsViews.ContractInput;
import com.erg.ergspringboot.ams.internal.drive.DriveFiles;
import com.erg.ergspringboot.ams.internal.drive.DriveFiles.DriveFile;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsContract;
import com.erg.ergspringboot.ams.persistence.AmsContractRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Contracts with a school (partnership, rental, sale) and their scanned document on Google Drive. */
@Service
public class ContractService {

    private static final String[] KINDS = {"partnership", "rental", "sale"};
    private static final String[] STATUSES = {"draft", "active", "ended"};

    private final AmsContractRepository contracts;
    private final AmsAssetRepository assets;
    private final EducationUnitRepository schools;
    private final CodeGenerator codes;
    private final DriveFiles drive;
    private final ActivityLog activity;
    private final Clock clock;

    ContractService(AmsContractRepository contracts, AmsAssetRepository assets, EducationUnitRepository schools,
            CodeGenerator codes, DriveFiles drive, ActivityLog activity, Clock clock) {
        this.contracts = contracts;
        this.assets = assets;
        this.schools = schools;
        this.codes = codes;
        this.drive = drive;
        this.activity = activity;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Contract> list(Actor actor) {
        Map<String, Long> assetCounts = new HashMap<>();
        for (Object[] row : assets.countByContract(actor.tenantId())) assetCounts.put((String) row[0], (Long) row[1]);
        Map<String, String> schoolNames = schoolNames(actor);
        return contracts.findByTenantIdOrderByStartDateDescCodeDesc(actor.tenantId()).stream()
                .map(c -> view(actor, c, schoolNames, assetCounts.getOrDefault(c.getId(), 0L))).toList();
    }

    @Transactional(readOnly = true)
    public Contract get(Actor actor, String id) {
        AmsContract c = find(actor, id);
        return view(actor, c, schoolNames(actor), assets.countByTenantIdAndContractId(actor.tenantId(), id));
    }

    /** The same school, kind and start date is the same contract: a resend answers the one that exists. */
    @Transactional
    public Contract create(Actor actor, ContractInput in) {
        if (in == null || in.kind() == null || in.schoolId() == null || in.startDate() == null) {
            throw AmsException.invalid("Cần loại hợp đồng, trường và ngày bắt đầu");
        }
        String kind = Wire.of(in.kind(), KINDS);
        EducationUnit school = schools.findByIdAndTenantId(in.schoolId(), actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_SCHOOL_NOT_FOUND", "Không tìm thấy trường"));
        var existing = contracts.findFirstByTenantIdAndSchoolIdAndKindAndStartDate(
                actor.tenantId(), school.getId(), kind, in.startDate());
        if (existing.isPresent()) return get(actor, existing.get().getId());
        checkDates(in.startDate(), in.endDate());
        AmsContract c = new AmsContract();
        c.setTenantId(actor.tenantId());
        c.setKind(kind);
        c.setSchoolId(school.getId());
        c.setStartDate(in.startDate());
        c.setEndDate(in.endDate());
        c.setStatus(in.status() == null ? "draft" : Wire.of(in.status(), STATUSES));
        c.setMonthlyFee(fee(actor, in.monthlyFee()));
        c.setCode(codes.yearly(actor.tenantId(), "contract-" + kind, prefix(kind), in.startDate().getYear()));
        contracts.save(c);
        activity.record(actor, "contract.create", "contract", c.getId(), "Tạo hợp đồng " + c.getCode());
        return get(actor, c.getId());
    }

    @Transactional
    public Contract patch(Actor actor, String id, ContractInput in) {
        AmsContract c = find(actor, id);
        if (in.kind() != null && !c.getKind().equals(Wire.of(in.kind(), KINDS))) {
            throw AmsException.invalid("Không đổi loại hợp đồng sau khi tạo");
        }
        if (in.schoolId() != null && !c.getSchoolId().equals(in.schoolId())) {
            throw AmsException.invalid("Không đổi trường của hợp đồng sau khi tạo");
        }
        if (in.startDate() != null) c.setStartDate(in.startDate());
        if (in.endDate() != null) c.setEndDate(in.endDate());
        checkDates(c.getStartDate(), c.getEndDate());
        if (in.status() != null) c.setStatus(Wire.of(in.status(), STATUSES));
        if (in.monthlyFee() != null) c.setMonthlyFee(fee(actor, in.monthlyFee()));
        contracts.save(c);
        activity.record(actor, "contract.update", "contract", id, "Sửa hợp đồng " + c.getCode());
        return get(actor, id);
    }

    @Transactional
    public void delete(Actor actor, String id) {
        AmsContract c = find(actor, id);
        if (assets.countByTenantIdAndContractId(actor.tenantId(), id) > 0) {
            throw AmsException.conflict("AMS_CONTRACT_IN_USE", "Hợp đồng còn tài sản gắn kèm, không thể xoá");
        }
        contracts.delete(c);
        activity.record(actor, "contract.delete", "contract", id, "Xoá hợp đồng " + c.getCode());
    }

    /**
     * Stores the scan on Drive and points the contract at it. The Drive call runs inside this transaction (rare, one
     * small file); a rollback afterwards leaves an unreferenced file in the AMS folder.
     */
    @Transactional
    public Contract attachDocument(Actor actor, String id, byte[] bytes) {
        AmsContract c = find(actor, id);
        Documents.Kind kind = Documents.check(bytes);
        DriveFile file = drive.upload(c.getCode() + "." + kind.extension(), kind.mime(), bytes,
                YearMonth.now(clock.withZone(AssetMapper.VIETNAM)));
        c.setDocumentFileId(file.id());
        c.setDocumentUrl(file.webViewLink());
        c.setDocumentName(c.getCode() + "." + kind.extension());
        contracts.save(c);
        activity.record(actor, "contract.document", "contract", id, "Tải tài liệu hợp đồng " + c.getCode());
        return get(actor, id);
    }

    private Contract view(Actor actor, AmsContract c, Map<String, String> schoolNames, long assetCount) {
        return new Contract(c.getId(), c.getCode(), c.getKind(), c.getSchoolId(), schoolNames.get(c.getSchoolId()),
                c.getStartDate(), c.getEndDate(), assetCount, actor.costRead() ? c.getMonthlyFee() : null, c.getStatus(),
                c.getDocumentUrl(), c.getDocumentName());
    }

    private Map<String, String> schoolNames(Actor actor) {
        Map<String, String> names = new HashMap<>();
        schools.findByTenantIdOrderByNameAsc(actor.tenantId()).forEach(s -> names.put(s.getId(), s.getName()));
        return names;
    }

    private static Long fee(Actor actor, Long value) {
        if (value == null) return null;
        AssetService.requireFinance(actor);
        if (value < 0) throw AmsException.invalid("Giá trị không được âm");
        return value;
    }

    private static void checkDates(LocalDate start, LocalDate end) {
        if (end != null && end.isBefore(start)) throw AmsException.invalid("Ngày kết thúc phải sau ngày bắt đầu");
    }

    private static String prefix(String kind) {
        return switch (kind) {
            case "partnership" -> "HĐLK";
            case "rental" -> "HĐT";
            default -> "HĐM";
        };
    }

    private AmsContract find(Actor actor, String id) {
        return contracts.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_CONTRACT_NOT_FOUND", "Không tìm thấy hợp đồng"));
    }
}
