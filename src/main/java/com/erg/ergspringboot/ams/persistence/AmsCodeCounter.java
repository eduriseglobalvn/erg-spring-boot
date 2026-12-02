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
@Table(name = "ams_code_counters")
public class AmsCodeCounter extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "scope", nullable = false)
    private String scope;

    @Column(name = "last_value", nullable = false)
    private Long lastValue = 0L;
}
