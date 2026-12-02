package com.erg.ergspringboot.ams.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ams_minutes")
public class AmsMinutes extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "movement_id", nullable = false)
    private String movementId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "signed_at")
    private OffsetDateTime signedAt;

    @Column(name = "signer_name")
    private String signerName;

    @Column(name = "drive_file_id")
    private String driveFileId;

    @Column(name = "file_url")
    private String fileUrl;
}
