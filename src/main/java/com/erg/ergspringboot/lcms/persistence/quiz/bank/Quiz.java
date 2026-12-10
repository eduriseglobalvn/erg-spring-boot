package com.erg.ergspringboot.lcms.persistence.quiz.bank;

import com.erg.ergspringboot.model.BaseEntity;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.curriculum.persistence.CurriculumLevel;
import com.erg.ergspringboot.curriculum.persistence.CurriculumSubject;
import com.erg.ergspringboot.curriculum.persistence.CurriculumTopic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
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
        name = "lms_quizzes",
        indexes = {
                @Index(name = "idx_lms_quizzes_tenant_status", columnList = "tenant_id, status"),
                @Index(name = "idx_lms_quizzes_tenant_subject", columnList = "tenant_id, subject_id")
        }
)
public class Quiz extends BaseEntity {

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "portal")
    private String portal;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "scope", columnDefinition = "jsonb")
    private ContentScope scope;

    private String title;

    private String subtitle;

    private String kind;

    @Column(name = "subject_id")
    private String subjectId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subject_id", referencedColumnName = "id", insertable = false, updatable = false)
    @ToString.Exclude
    private CurriculumSubject subject;

    @Column(name = "level_id")
    private String levelId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "level_id", referencedColumnName = "id", insertable = false, updatable = false)
    @ToString.Exclude
    private CurriculumLevel level;

    @Column(name = "category_id")
    private String categoryId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", referencedColumnName = "id", insertable = false, updatable = false)
    @ToString.Exclude
    private CurriculumTopic category;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "topic_ids", columnDefinition = "jsonb")
    private List<String> topicIds;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "question_ids", columnDefinition = "jsonb")
    private List<String> questionIds;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "slides", columnDefinition = "jsonb")
    private List<Object> slides;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "settings", columnDefinition = "jsonb")
    private Map<String, Object> settings;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result", columnDefinition = "jsonb")
    private Map<String, Object> result;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "theme", columnDefinition = "jsonb")
    private Map<String, Object> theme;

    @Column(name = "theme_id")
    private String themeId;

    private String status;

    @Column(name = "lifecycle_state", nullable = false, length = 32)
    private String lifecycleState = "DRAFT";

    private Integer version;

    @Column(name = "package_hash")
    private String packageHash;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "current_version_id")
    private String currentVersionId;

    @Column(name = "latest_draft_id")
    private String latestDraftId;

    @Column(name = "owner_user_id")
    private String ownerUserId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_user_id", referencedColumnName = "id", insertable = false, updatable = false)
    @ToString.Exclude
    private User owner;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content_scope", columnDefinition = "jsonb")
    private Map<String, Object> contentScope;

    @Column(name = "schema_version")
    private Integer schemaVersion;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

    /** When the owning teacher shared it with the tenant's other teachers; null while private. */
    @Column(name = "shared_at")
    private OffsetDateTime sharedAt;

    /** "Bài tập ngoài KCT": built by the training office outside the curriculum, so it has no subject/level/topic placement. */
    @Column(name = "off_curriculum", nullable = false)
    private boolean offCurriculum;

    /** Optional group of an off-curriculum quiz in the assign picker, e.g. "IC3". */
    @Column(name = "collection_label", length = 120)
    private String collectionLabel;

    @jakarta.persistence.Version
    @Column(name = "record_version", nullable = false)
    private Long recordVersion = 0L;
}
