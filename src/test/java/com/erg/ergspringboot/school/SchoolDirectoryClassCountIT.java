package com.erg.ergspringboot.school;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.calendar.TeachingScheduleITBase;
import com.erg.ergspringboot.school.persistence.SchoolOperationsReadRepository;
import com.erg.ergspringboot.school.persistence.projection.SchoolDirectoryRowProjection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

/** The school list counts the classes of each school's current year and those with a published timetable. */
class SchoolDirectoryClassCountIT extends TeachingScheduleITBase {

    @Autowired SchoolOperationsReadRepository directory;

    @Test
    void countsCurrentYearClassesAndThoseWithAPublishedTimetable() {
        String tenant = id();
        String subject = subject(tenant, "Tin học");
        String school = school(tenant, "A school");
        String year = id();
        write("insert into school_academic_years (id, tenant_id, school_id, start_year, end_year, status) values (?, ?, ?, 2026, 2027, 'CURRENT')",
                year, tenant, school);
        profile(tenant, school, year);
        String published = classOf(tenant, school, "6A", "2026–2027", "ACTIVE"); // en dash, as the setup screen sends it
        String draftOnly = classOf(tenant, school, "6B", "2026-2027", "ACTIVE");
        classOf(tenant, school, "6C", "2026 - 2027", "ACTIVE");
        String lastYear = classOf(tenant, school, "5A", "2025-2026", "ACTIVE");
        classOf(tenant, school, "6D", "2026-2027", "ARCHIVED");
        String batch = batch(tenant, school, "PUBLISHED", "HK1");
        event(tenant, batch, school, published, subject, "PUBLISHED", at("2026-11-16", "07:00"), 1, null, null, null);
        event(tenant, batch, school, published, subject, "PUBLISHED", at("2026-11-17", "07:00"), 1, null, null, null);
        event(tenant, batch, school, draftOnly, subject, "DRAFT", at("2026-11-16", "08:00"), 2, null, null, null);
        event(tenant, batch, school, lastYear, subject, "PUBLISHED", at("2026-11-16", "09:00"), 3, null, null, null);

        String noYear = school(tenant, "B school");
        profile(tenant, noYear, null);
        classOf(tenant, noYear, "1A", null, "ACTIVE");
        classOf(tenant, noYear, "1B", "2025-2026", "ACTIVE");

        String empty = school(tenant, "C school");
        profile(tenant, empty, null);

        Map<String, SchoolDirectoryRowProjection> rows = directory
                .findDirectory(tenant, List.of(), true, null, null, null, PageRequest.of(0, 50))
                .stream().collect(Collectors.toMap(SchoolDirectoryRowProjection::getId, row -> row));

        // 6A, 6B and 6C are this year's (any dash spelling); 5A is last year's and 6D is archived. Only 6A has a published lesson.
        assertThat(rows.get(school).getClassCount()).isEqualTo(3);
        assertThat(rows.get(school).getScheduledClassCount()).isEqualTo(1);
        // without a current year every live class counts, as before
        assertThat(rows.get(noYear).getClassCount()).isEqualTo(2);
        assertThat(rows.get(noYear).getScheduledClassCount()).isZero();
        assertThat(rows.get(empty).getClassCount()).isZero();
        assertThat(rows.get(empty).getScheduledClassCount()).isZero();
    }

    private void profile(String tenant, String school, String currentYear) {
        write("insert into school_operational_profiles (school_id, tenant_id, school_type, onboarding_status, current_academic_year_id)"
                + " values (?, ?, 'SECONDARY', 'ACTIVE', ?)", school, tenant, currentYear);
    }

    private String classOf(String tenant, String school, String name, String academicYear, String status) {
        String id = id();
        write("insert into academic_classes (id, tenant_id, school_id, name, academic_year, status, created_at, updated_at)"
                + " values (?, ?, ?, ?, ?, ?, now(), now())", id, tenant, school, name, academicYear, status);
        return id;
    }
}
