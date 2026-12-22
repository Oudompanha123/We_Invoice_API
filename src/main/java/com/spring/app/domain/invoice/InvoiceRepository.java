package com.spring.app.domain.invoice;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long>, JpaSpecificationExecutor<Invoice> {

    List<Invoice> findByErpSystemIdAndInvoiceNoIn(Long erpSystemId, Collection<String> invoiceNos);

    /** Invoices of every ERP system the user owns (for connected client apps). */
    @EntityGraph(attributePaths = "erpSystem")
    Page<Invoice> findByErpSystemOwnerUserId(Long ownerUserId, Pageable pageable);

    @EntityGraph(attributePaths = "erpSystem")
    Optional<Invoice> findByIdAndErpSystemOwnerUserId(Long id, Long ownerUserId);
}
