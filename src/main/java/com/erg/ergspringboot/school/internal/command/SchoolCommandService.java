package com.erg.ergspringboot.school.internal.command;

import com.erg.ergspringboot.common.request.school.SchoolRequests.SchoolLocationInput;
import com.erg.ergspringboot.common.response.school.SchoolResponses.SchoolLocation;
import com.erg.ergspringboot.school.SchoolLocationException;
import com.erg.ergspringboot.school.SchoolLocationStore;
import java.time.OffsetDateTime;
import java.util.Objects;
import org.springframework.http.HttpStatus;

import static com.erg.ergspringboot.common.request.school.SchoolRequests.*;
import static com.erg.ergspringboot.common.response.school.SchoolResponses.*;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.school.persistence.SchoolAcademicYear;
import com.erg.ergspringboot.school.persistence.SchoolGrade;
import com.erg.ergspringboot.school.persistence.SchoolOperationalProfile;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.school.persistence.SchoolAcademicYearRepository;
import com.erg.ergspringboot.school.persistence.SchoolGradeRepository;
import com.erg.ergspringboot.school.persistence.SchoolOperationalProfileRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SchoolCommandService {
    private static final Set<String> SCHOOL_TYPES = Set.of(
            "PRIMARY", "SECONDARY", "HIGH_SCHOOL", "UNIVERSITY", "TRAINING_CENTER");
    private static final Set<String> PROFILE_STATUSES = Set.of("DRAFT", "ONBOARDING", "ACTIVE", "PAUSED", "ARCHIVED");
    private static final Pattern NON_SLUG = Pattern.compile("[^a-z0-9]+");

    private final EducationUnitRepository unitRepository;
    private final SchoolOperationalProfileRepository profileRepository;
    private final SchoolAcademicYearRepository yearRepository;
    private final SchoolGradeRepository gradeRepository;
    private final ClassroomRepository classroomRepository;
    private final SchoolArchiveHolds archiveHolds;
    private final SchoolLocationStore locations;

    public SchoolCommandService(
            EducationUnitRepository unitRepository,
            SchoolOperationalProfileRepository profileRepository,
            SchoolAcademicYearRepository yearRepository,
            SchoolGradeRepository gradeRepository,
            ClassroomRepository classroomRepository,
            SchoolArchiveHolds archiveHolds,
            SchoolLocationStore locations
    ) {
        this.locations = locations;
        this.archiveHolds = archiveHolds;
        this.unitRepository = unitRepository;
        this.profileRepository = profileRepository;
        this.yearRepository = yearRepository;
        this.gradeRepository = gradeRepository;
        this.classroomRepository = classroomRepository;
    }

    @Transactional
    @CacheEvict(cacheNames = {"organizationEducationUnits", "organizationEducationUnitEntities", "lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public SchoolResponse create(CreateSchoolRequest request, UserAccessContext access) {
        String type = schoolType(request.schoolType());
        String schoolId = IdGenerator.newId();
        assertNameFree(access.tenantId(), request.name(), schoolId);
        String slug = uniqueSlug(access.tenantId(), request.name(), schoolId);
        if (request.location() != null) requireAddress(trim(request.address()));

        EducationUnit unit = new EducationUnit();
        unit.setId(schoolId);
        unit.setTenantId(access.tenantId());
        unit.setName(request.name().trim());
        unit.setSlug(slug);
        unit.setType(type);
        unit.setStatus(profileStatus(request.status(), "ONBOARDING"));
        unit.setCreatedBy(access.userId());
        unit.setSource("LCMS");
        unitRepository.save(unit);

        SchoolAcademicYear year = newYear(access, schoolId, request.academicYearStart(), null, null, "CURRENT");
        yearRepository.save(year);

        SchoolOperationalProfile profile = new SchoolOperationalProfile();
        profile.setSchoolId(schoolId);
        profile.setTenantId(access.tenantId());
        profile.setSchoolType(type);
        profile.setAddress(trim(request.address()));
        profile.setDistrict(trim(request.district()));
        profile.setPrincipalName(trim(request.principalName()));
        profile.setContactPhone(trim(request.contactPhone()));
        profile.setContactEmail(trim(request.contactEmail()));
        profile.setOnboardingStatus(unit.getStatus());
        profile.setCurrentAcademicYearId(year.getId());
        profile.setCreatedBy(access.userId());
        profile.setUpdatedBy(access.userId());
        profileRepository.save(profile);

        List<SchoolGrade> grades = createMissingDefaultGrades(access.tenantId(), schoolId, year.getId(), type);
        if (request.location() != null) {
            locations.save(access.tenantId(), access.userId(), schoolId, unit.getName(), profile.getAddress(), true, request.location());
        }
        return response(unit, profile, year, grades);
    }

    @Transactional
    @CacheEvict(cacheNames = {"organizationEducationUnits", "organizationEducationUnitEntities", "lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public SchoolResponse update(String schoolId, UpdateSchoolRequest request, UserAccessContext access) {
        assertScope(access, schoolId);
        EducationUnit unit = unit(access, schoolId);
        SchoolOperationalProfile profile = profile(access, schoolId);
        SchoolLocationInput location = request.location();
        SchoolLocation current = locations.main(access.tenantId(), schoolId).orElse(null);
        // before the version check: a moved location often bumps the version too, and the form has to know which it was
        if (location != null && !Objects.equals(current == null ? null : current.revision(), trim(location.revision()))) {
            throw new SchoolLocationException(HttpStatus.CONFLICT, "SCHOOL_LOCATION_CHANGED",
                    "Vị trí trường vừa được đổi ở nơi khác, tải lại rồi sửa");
        }
        if (profile.getVersion() != request.version()) throw new ConflictException("School profile has been updated by another request.");

        String previousType = profile.getSchoolType();
        String nextType = request.schoolType() == null ? previousType : schoolType(request.schoolType());
        if (!previousType.equals(nextType) && classroomRepository.countByTenantIdAndSchoolIdAndStatusIgnoreCase(access.tenantId(), schoolId, "active") > 0) {
            throw new ConflictException("School type cannot change while active classes exist.");
        }
        if (request.name() != null && !request.name().isBlank()) {
            // Only a rename is checked: a school that already shares its name (older data) must stay editable.
            if (!nameKey(request.name()).equals(nameKey(unit.getName()))) assertNameFree(access.tenantId(), request.name(), schoolId);
            unit.setName(request.name().trim());
        }
        unit.setType(nextType);
        profile.setSchoolType(nextType);
        String address = request.address() == null ? profile.getAddress() : trim(request.address());
        boolean noAddress = address == null || address.isBlank();
        if (location != null) requireAddress(address);
        boolean addressChanged = request.address() != null && !noAddress && !address.equals(profile.getAddress());
        // a blank one does not wipe the address the location shows
        if (request.address() != null && !(noAddress && current != null)) profile.setAddress(address);
        if (request.district() != null) profile.setDistrict(trim(request.district()));
        if (request.principalName() != null) profile.setPrincipalName(trim(request.principalName()));
        if (request.contactPhone() != null) profile.setContactPhone(trim(request.contactPhone()));
        if (request.contactEmail() != null) profile.setContactEmail(trim(request.contactEmail()));
        if (request.status() != null) {
            String status = profileStatus(request.status(), null);
            profile.setOnboardingStatus(status);
            unit.setStatus(status);
        }
        profile.setUpdatedBy(access.userId());
        // saving the location moves the school's version, so the other of two forms saved together is refused
        if (location != null) profile.setUpdatedAt(OffsetDateTime.now());
        unitRepository.save(unit);
        profileRepository.save(profile);

        SchoolAcademicYear year = currentYear(access, profile);
        List<SchoolGrade> grades = createMissingDefaultGrades(access.tenantId(), schoolId, year.getId(), nextType);
        if (location != null) {
            locations.save(access.tenantId(), access.userId(), schoolId, unit.getName(), address, addressChanged, location);
        } else if (addressChanged && current != null) {
            locations.copyAddress(access.tenantId(), access.userId(), schoolId, address);
        }
        return response(unit, profile, year, grades);
    }

    @Transactional
    @CacheEvict(cacheNames = {"organizationEducationUnits", "organizationEducationUnitEntities", "lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public CommandResult archive(String schoolId, UserAccessContext access) {
        assertScope(access, schoolId);
        EducationUnit unit = unit(access, schoolId);
        SchoolOperationalProfile profile = profile(access, schoolId);
        // Locks the school's open classes, students and their logins; restore reopens exactly those.
        if (!"ARCHIVED".equalsIgnoreCase(unit.getStatus())) archiveHolds.archive(access.tenantId(), schoolId, access.userId());
        unit.setStatus("ARCHIVED");
        profile.setOnboardingStatus("ARCHIVED");
        profile.setUpdatedBy(access.userId());
        unitRepository.save(unit);
        profileRepository.save(profile);
        return new CommandResult(schoolId, "ARCHIVED", profile.getVersion());
    }

    @Transactional
    @CacheEvict(cacheNames = {"organizationEducationUnits", "organizationEducationUnitEntities", "lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public CommandResult restore(String schoolId, UserAccessContext access) {
        assertScope(access, schoolId);
        EducationUnit unit = unit(access, schoolId);
        SchoolOperationalProfile profile = profile(access, schoolId);
        archiveHolds.restore(access.tenantId(), schoolId, access.userId());
        unit.setStatus("PAUSED");
        profile.setOnboardingStatus("PAUSED");
        profile.setUpdatedBy(access.userId());
        unitRepository.save(unit);
        profileRepository.save(profile);
        return new CommandResult(schoolId, "PAUSED", profile.getVersion());
    }

    @Transactional
    @CacheEvict(cacheNames = {"lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public AcademicYearResponse createAcademicYear(String schoolId, CreateAcademicYearRequest request, UserAccessContext access) {
        assertScope(access, schoolId);
        unit(access, schoolId);
        if (request.endsOn() != null && request.startsOn() != null && request.endsOn().isBefore(request.startsOn())) {
            throw new BadRequestException("Academic year end date must not be before its start date.");
        }
        if (yearRepository.existsByTenantIdAndSchoolIdAndStartYear(access.tenantId(), schoolId, request.startYear())) {
            throw new ConflictException("Academic year already exists.");
        }
        String status = Boolean.TRUE.equals(request.activate()) ? "CURRENT" : "PLANNED";
        if ("CURRENT".equals(status)) closeCurrent(access, schoolId);
        SchoolAcademicYear year = newYear(access, schoolId, request.startYear(), request.startsOn(), request.endsOn(), status);
        yearRepository.save(year);
        if ("CURRENT".equals(status)) setCurrentYear(access, schoolId, year);
        createMissingDefaultGrades(access.tenantId(), schoolId, year.getId(), profile(access, schoolId).getSchoolType());
        return yearResponse(year);
    }

    /** The class log counts school weeks from startsOn, so it has to be correctable after the year exists. */
    @Transactional
    @CacheEvict(cacheNames = {"lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public AcademicYearResponse updateAcademicYear(String schoolId, String yearId, UpdateAcademicYearRequest request, UserAccessContext access) {
        assertScope(access, schoolId);
        SchoolAcademicYear year = year(access, schoolId, yearId);
        if (year.getVersion() != request.version()) throw new ConflictException("Academic year has been updated by another request.");
        if (request.endsOn() != null && request.startsOn() != null && request.endsOn().isBefore(request.startsOn())) {
            throw new BadRequestException("Academic year end date must not be before its start date.");
        }
        year.setStartsOn(request.startsOn());
        year.setEndsOn(request.endsOn());
        year.setUpdatedBy(access.userId());
        return yearResponse(yearRepository.saveAndFlush(year));
    }

    @Transactional
    @CacheEvict(cacheNames = {"lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public AcademicYearResponse activateAcademicYear(String schoolId, String yearId, VersionRequest request, UserAccessContext access) {
        assertScope(access, schoolId);
        SchoolAcademicYear year = year(access, schoolId, yearId);
        if (year.getVersion() != request.version()) throw new ConflictException("Academic year has been updated by another request.");
        closeCurrent(access, schoolId);
        year.setStatus("CURRENT");
        year.setUpdatedBy(access.userId());
        yearRepository.save(year);
        setCurrentYear(access, schoolId, year);
        return yearResponse(year);
    }

    @Transactional
    @CacheEvict(cacheNames = {"lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public AcademicYearResponse closeAcademicYear(String schoolId, String yearId, VersionRequest request, UserAccessContext access) {
        assertScope(access, schoolId);
        SchoolAcademicYear year = year(access, schoolId, yearId);
        if (year.getVersion() != request.version()) throw new ConflictException("Academic year has been updated by another request.");
        year.setStatus("CLOSED");
        year.setUpdatedBy(access.userId());
        yearRepository.save(year);
        SchoolOperationalProfile profile = profile(access, schoolId);
        if (yearId.equals(profile.getCurrentAcademicYearId())) {
            profile.setCurrentAcademicYearId(null);
            profile.setUpdatedBy(access.userId());
            profileRepository.save(profile);
        }
        return yearResponse(year);
    }

    @Transactional
    @CacheEvict(cacheNames = {"lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public GradeSyncResponse syncDefaultGrades(String schoolId, UserAccessContext access) {
        assertScope(access, schoolId);
        SchoolOperationalProfile profile = profile(access, schoolId);
        SchoolAcademicYear year = currentYear(access, profile);
        int before = gradeRepository.findByTenantIdAndSchoolIdAndAcademicYearIdOrderBySortOrderAsc(access.tenantId(), schoolId, year.getId()).size();
        List<SchoolGrade> grades = createMissingDefaultGrades(access.tenantId(), schoolId, year.getId(), profile.getSchoolType());
        int created = Math.max(0, grades.size() - before);
        return new GradeSyncResponse(year.getId(), created, before, grades.stream().map(this::gradeResponse).toList());
    }

    @Transactional
    @CacheEvict(cacheNames = {"lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public GradeResponse createGrade(String schoolId, CreateGradeRequest request, UserAccessContext access) {
        assertScope(access, schoolId);
        SchoolOperationalProfile profile = profile(access, schoolId);
        SchoolAcademicYear year = currentYear(access, profile);
        String code = request.gradeCode().trim().toUpperCase(Locale.ROOT);
        if (gradeRepository.findByTenantIdAndSchoolIdAndAcademicYearIdAndGradeCode(access.tenantId(), schoolId, year.getId(), code).isPresent()) {
            throw new ConflictException("Grade code already exists in the current academic year.");
        }
        SchoolGrade grade = grade(access.tenantId(), schoolId, year.getId(), code, request.label().trim(), request.sortOrder(), "MANUAL");
        grade.setStatus(gradeStatus(request.status()));
        return gradeResponse(gradeRepository.save(grade));
    }

    @Transactional
    @CacheEvict(cacheNames = {"lcmsSchoolDirectory", "lcmsSchoolOperations"}, allEntries = true)
    public GradeResponse updateGrade(String schoolId, String gradeId, UpdateGradeRequest request, UserAccessContext access) {
        assertScope(access, schoolId);
        SchoolOperationalProfile profile = profile(access, schoolId);
        SchoolGrade grade = gradeRepository.findById(gradeId)
                .filter(value -> value.getTenantId().equals(access.tenantId()) && value.getSchoolId().equals(schoolId))
                .orElseThrow(() -> new ResourceNotFoundException("School grade not found."));
        if (request.label() != null && !request.label().isBlank()) grade.setLabel(request.label().trim());
        if (request.sortOrder() != null) grade.setSortOrder(request.sortOrder());
        if (request.status() != null) grade.setStatus(gradeStatus(request.status()));
        profile.setUpdatedBy(access.userId());
        return gradeResponse(gradeRepository.save(grade));
    }

    private List<SchoolGrade> createMissingDefaultGrades(String tenantId, String schoolId, String yearId, String type) {
        List<Integer> defaults = switch (type) {
            case "PRIMARY" -> List.of(1, 2, 3, 4, 5);
            case "SECONDARY" -> List.of(6, 7, 8, 9);
            case "HIGH_SCHOOL" -> List.of(10, 11, 12);
            default -> List.of();
        };
        List<SchoolGrade> existing = new ArrayList<>(gradeRepository
                .findByTenantIdAndSchoolIdAndAcademicYearIdOrderBySortOrderAsc(tenantId, schoolId, yearId));
        Set<String> codes = existing.stream().map(SchoolGrade::getGradeCode).collect(java.util.stream.Collectors.toSet());
        for (Integer number : defaults) {
            String code = String.valueOf(number);
            if (!codes.contains(code)) existing.add(gradeRepository.save(grade(tenantId, schoolId, yearId, code, "Khối " + number, number, "DEFAULT")));
        }
        return existing.stream().sorted(java.util.Comparator.comparingInt(SchoolGrade::getSortOrder)).toList();
    }

    private SchoolGrade grade(String tenantId, String schoolId, String yearId, String code, String label, int order, String source) {
        SchoolGrade grade = new SchoolGrade();
        grade.setTenantId(tenantId); grade.setSchoolId(schoolId); grade.setAcademicYearId(yearId);
        grade.setGradeCode(code); grade.setLabel(label); grade.setSortOrder(order);
        grade.setStatus("ACTIVE"); grade.setSource(source);
        return grade;
    }

    private SchoolAcademicYear newYear(UserAccessContext access, String schoolId, int startYear,
                                       java.time.LocalDate startsOn, java.time.LocalDate endsOn, String status) {
        SchoolAcademicYear year = new SchoolAcademicYear();
        year.setId(IdGenerator.newId()); year.setTenantId(access.tenantId()); year.setSchoolId(schoolId);
        year.setStartYear(startYear); year.setEndYear(startYear + 1); year.setStartsOn(startsOn); year.setEndsOn(endsOn);
        year.setStatus(status); year.setCreatedBy(access.userId()); year.setUpdatedBy(access.userId());
        return year;
    }

    private void closeCurrent(UserAccessContext access, String schoolId) {
        yearRepository.findFirstByTenantIdAndSchoolIdAndStatus(access.tenantId(), schoolId, "CURRENT").ifPresent(current -> {
            current.setStatus("CLOSED"); current.setUpdatedBy(access.userId()); yearRepository.save(current);
        });
    }

    private void setCurrentYear(UserAccessContext access, String schoolId, SchoolAcademicYear year) {
        SchoolOperationalProfile profile = profile(access, schoolId);
        profile.setCurrentAcademicYearId(year.getId()); profile.setUpdatedBy(access.userId()); profileRepository.save(profile);
    }

    private SchoolAcademicYear currentYear(UserAccessContext access, SchoolOperationalProfile profile) {
        if (profile.getCurrentAcademicYearId() == null) throw new ConflictException("School has no current academic year.");
        return year(access, profile.getSchoolId(), profile.getCurrentAcademicYearId());
    }

    private SchoolAcademicYear year(UserAccessContext access, String schoolId, String yearId) {
        return yearRepository.findByIdAndTenantIdAndSchoolId(yearId, access.tenantId(), schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic year not found."));
    }

    private EducationUnit unit(UserAccessContext access, String schoolId) {
        return unitRepository.findByIdAndTenantId(schoolId, access.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("School not found."));
    }

    private SchoolOperationalProfile profile(UserAccessContext access, String schoolId) {
        return profileRepository.findBySchoolIdAndTenantId(schoolId, access.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("School operational profile not found."));
    }

    private static void requireAddress(String address) {
        if (address == null || address.isBlank()) {
            throw new SchoolLocationException(HttpStatus.BAD_REQUEST, "ADDRESS_REQUIRED", "Nhập địa chỉ");
        }
    }

    private void assertScope(UserAccessContext access, String schoolId) {
        if (!access.canAccessEducationUnit(schoolId)) throw new ForbiddenException("School scope is not allowed for the authenticated principal.");
    }

    private SchoolResponse response(EducationUnit unit, SchoolOperationalProfile profile, SchoolAcademicYear year, List<SchoolGrade> grades) {
        return new SchoolResponse(unit.getId(), unit.getName(), unit.getSlug(), profile.getSchoolType(), profile.getOnboardingStatus(),
                profile.getAddress(), profile.getDistrict(), profile.getPrincipalName(), profile.getContactPhone(), profile.getContactEmail(),
                profile.getVersion(), yearResponse(year), grades.stream().map(this::gradeResponse).toList(),
                locations.main(unit.getTenantId(), unit.getId()).orElse(null));
    }

    private AcademicYearResponse yearResponse(SchoolAcademicYear year) {
        return new AcademicYearResponse(year.getId(), year.getStartYear(), year.getEndYear(),
                year.getStartYear() + "–" + year.getEndYear(), year.getStatus(), year.getStartsOn(), year.getEndsOn(), year.getVersion());
    }

    private GradeResponse gradeResponse(SchoolGrade grade) {
        return new GradeResponse(grade.getId(), grade.getAcademicYearId(), grade.getGradeCode(), grade.getLabel(),
                grade.getSortOrder(), grade.getStatus(), grade.getSource());
    }

    private String uniqueSlug(String tenantId, String name, String id) {
        String ascii = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String base = NON_SLUG.matcher(ascii.toLowerCase(Locale.ROOT)).replaceAll("-").replaceAll("(^-|-$)", "");
        if (base.isBlank()) base = "school";
        return unitRepository.existsByTenantIdAndSlugIgnoreCase(tenantId, base) ? base + "-" + id.substring(Math.max(0, id.length() - 6)) : base;
    }

    /** Compared in Java, not SQL: Postgres lower() on a C-locale database leaves Vietnamese capitals untouched. */
    private void assertNameFree(String tenantId, String name, String selfId) {
        String wanted = nameKey(name);
        boolean taken = unitRepository.findByTenantIdOrderByNameAsc(tenantId).stream()
                .filter(u -> !u.getId().equals(selfId) && !"ARCHIVED".equalsIgnoreCase(u.getStatus()))
                .anyMatch(u -> wanted.equals(nameKey(u.getName())));
        if (taken) throw new ConflictException("Tên trường đã tồn tại");
    }

    private static String nameKey(String name) {
        return name == null ? "" : Normalizer.normalize(name.trim(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private String schoolType(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!SCHOOL_TYPES.contains(normalized)) throw new BadRequestException("Unsupported school type.");
        return normalized;
    }

    private String profileStatus(String value, String fallback) {
        String normalized = value == null || value.isBlank() ? fallback : value.trim().toUpperCase(Locale.ROOT);
        if (normalized == null || !PROFILE_STATUSES.contains(normalized)) throw new BadRequestException("Unsupported school status.");
        return normalized;
    }

    private String gradeStatus(String value) {
        String normalized = value == null || value.isBlank() ? "ACTIVE" : value.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("ACTIVE", "INACTIVE", "ARCHIVED").contains(normalized)) throw new BadRequestException("Unsupported grade status.");
        return normalized;
    }

    private String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
