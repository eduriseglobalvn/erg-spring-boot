package com.erg.ergspringboot.timekeeping.persistence;

import jakarta.persistence.AttributeOverride;
import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Who punches at which school, in which weekly periods, from and to which day (erg-system#584). */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "tk_school_assignments")
@AttributeOverride(name = "createdAt", column = @Column(name = "created_at", nullable = false))
public class TkSchoolAssignment extends BaseEntity {

    /**
     * One weekly period block; {@code slotId} = weekday-part-periodNo. The clock times and names are what the timetable
     * said when it was picked, for display only.
     */
    public record Slot(String slotId, int weekday, int periodNo, int periodCount, String start, String end,
            String className, String subjectName) {}

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "school_id", nullable = false)
    private String schoolId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "slots", nullable = false, columnDefinition = "jsonb")
    private List<Slot> slots = new ArrayList<>();

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Column(name = "stopped_at")
    private OffsetDateTime stoppedAt;

    @Column(name = "stopped_by")
    private String stoppedBy;

    /** The row whose slot change opened this one; a stop of that row takes this one with it. */
    @Column(name = "continues_id")
    private String continuesId;

    @Column(name = "created_by", nullable = false)
    private String createdBy;
}
