package com.erg.ergspringboot.ams.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ams_rooms")
public class AmsRoom extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "school_id", nullable = false)
    private String schoolId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "seat_count", nullable = false)
    private Integer seatCount = 0;

    @Column(name = "grid_rows", nullable = false)
    private Integer gridRows = 0;

    @Column(name = "grid_cols", nullable = false)
    private Integer gridCols = 0;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
