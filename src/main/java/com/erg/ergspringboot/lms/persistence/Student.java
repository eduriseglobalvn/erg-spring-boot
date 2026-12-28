package com.erg.ergspringboot.lms.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.text.Normalizer;
import java.time.OffsetDateTime;
import java.util.Locale;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Migrated from erg-go internal/modules/lms/application/service/entities.go.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@Entity
@Table(
        name = "lms_students",
        indexes = {
                @Index(name = "idx_lms_students_tenant_school", columnList = "tenant_id, school_id"),
                @Index(name = "idx_lms_students_tenant_academic_class", columnList = "tenant_id, academic_class_id"),
                @Index(name = "idx_lms_students_tenant_auth_user", columnList = "tenant_id, auth_user_id"),
                @Index(name = "idx_lms_students_tenant_code", columnList = "tenant_id, student_code")
        }
)
public class Student extends BaseEntity {

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "school_id")
    private String schoolId;

    @Column(name = "academic_class_id")
    private String academicClassId;

    @Column(name = "student_code")
    private String studentCode;

    @Column(name = "full_name")
    private String fullName;

    /** NFC, whitespace collapsed, lower-cased copy of fullName, kept in sync below; the import matches on it. */
    @Column(name = "full_name_normalized")
    private String fullNameNormalized;

    private String username;

    @Column(name = "auth_user_id")
    private String authUserId;

    private String email;

    private String gender;

    private OffsetDateTime birthday;

    private String phone;

    private String address;

    @Column(name = "parent_name")
    private String parentName;

    @Column(name = "parent_phone")
    private String parentPhone;

    @Column(name = "parent_email")
    private String parentEmail;

    @Column(name = "parent_relationship")
    private String parentRelationship;

    @Column(name = "enrollment_date")
    private OffsetDateTime enrollmentDate;

    private String note;

    private String status;

    /** Set while a teacher's report that the student left waits for the academic office; cleared when it is rejected. */
    @Column(name = "withdrawal_requested_at")
    private OffsetDateTime withdrawalRequestedAt;

    @Column(name = "withdrawal_requested_by")
    private String withdrawalRequestedBy;

    @Column(name = "withdrawal_reason")
    private String withdrawalReason;

    /** Hidden "Học sinh thử" used by teachers to preview the student portal; never counted anywhere. */
    @Column(name = "preview", nullable = false)
    private boolean preview;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metrics", columnDefinition = "jsonb")
    private StudentMetrics metrics;

    @Version
    @Column(name = "record_version", nullable = false)
    private Long recordVersion;

    /** NFC, inner whitespace (incl. NBSP) collapsed to one space, trimmed, lower-cased. Mirrors the V189 backfill. */
    public static String normalizeName(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFC)
                .replaceAll("[\\s\\u00A0]+", " ").trim().toLowerCase(Locale.ROOT);
    }

    @PrePersist
    @PreUpdate
    void syncNormalizedName() {
        fullNameNormalized = fullName == null ? null : normalizeName(fullName);
    }
}
