package com.erg.ergspringboot.ams.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ams_capture_rows")
public class AmsCaptureRow extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "session_id", nullable = false)
    private String sessionId;

    @Column(name = "host_name", nullable = false)
    private String hostName;

    @Column(name = "serial")
    private String serial;

    @Column(name = "board_uuid")
    private String boardUuid;

    @Column(name = "model")
    private String model;

    @Column(name = "asset_id")
    private String assetId;

    @Column(name = "seat_no")
    private Integer seatNo;

    @Column(name = "result", nullable = false)
    private String result;
}
