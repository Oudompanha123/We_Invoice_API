package com.spring.app.domain.erp;

import com.spring.app.enums.Status;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ErpSystemRepository extends JpaRepository<ErpSystem, Long>, JpaSpecificationExecutor<ErpSystem> {

    Optional<ErpSystem> findByIdAndStatus(Long id, Status status);

    Optional<ErpSystem> findByClientIdAndStatus(String clientId, Status status);

    boolean existsByVatTinAndSystemNameIgnoreCaseAndStatus(String vatTin, String systemName, Status status);

    boolean existsByVatTinAndSystemNameIgnoreCaseAndStatusAndIdNot(String vatTin, String systemName, Status status, Long id);

    boolean existsByClientId(String clientId);

    @Query("select e from ErpSystem e where e.status = 'ACTIVE' order by e.systemName")
    List<ErpSystem> findAllActive();

    /** Active ERP systems of the companies with these tax IDs (receivers of invoice.received webhooks) */
    @Query("select e from ErpSystem e join fetch e.owner where e.status = 'ACTIVE' and e.vatTin in ?1")
    List<ErpSystem> findAllActiveByVatTinIn(java.util.Collection<String> vatTins);

    @Query("select e from ErpSystem e where e.status = 'ACTIVE' and e.apiKey is null")
    List<ErpSystem> findAllActiveWithoutApiKey();

    @Query("select e from ErpSystem e where e.status = 'ACTIVE' and e.owner.userId = ?1 order by e.systemName")
    List<ErpSystem> findAllActiveByOwner(Long ownerUserId);
}
