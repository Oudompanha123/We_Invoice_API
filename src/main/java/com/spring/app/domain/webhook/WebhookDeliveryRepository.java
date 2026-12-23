package com.spring.app.domain.webhook;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

import java.time.Instant;
import java.util.List;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, Long> {

    /**
     * Pending deliveries that are due, locked so that two servers never send the same one
     * (lock timeout -2 = SKIP LOCKED on PostgreSQL).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select d from WebhookDelivery d where d.status = 'PENDING' and d.nextAttemptAt <= ?1 order by d.nextAttemptAt")
    List<WebhookDelivery> lockDue(Instant now, Pageable pageable);

    List<WebhookDelivery> findByErpSystemIdOrderByIdDesc(Long erpSystemId, Pageable pageable);

    List<WebhookDelivery> findByErpSystemIdOrderByIdAsc(Long erpSystemId);
}
