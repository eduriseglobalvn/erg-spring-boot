package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsLotRepository extends JpaRepository<AmsLot, String> {

    Optional<AmsLot> findByIdAndTenantId(String id, String tenantId);

    List<AmsLot> findByTenantIdOrderByPurchaseDateDescCodeDesc(String tenantId);

    List<AmsLot> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    Optional<AmsLot> findByTenantIdAndSupplierIgnoreCaseAndInvoiceNoIgnoreCase(
            String tenantId, String supplier, String invoiceNo);
}
