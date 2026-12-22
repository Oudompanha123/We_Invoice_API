package com.spring.app.domain.client;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ClientConnectionRepository extends JpaRepository<ClientConnection, Long> {

    Optional<ClientConnection> findByApiClientIdAndUserUserId(Long apiClientId, Long userId);

    Optional<ClientConnection> findByMemberIdAndApiClientId(String memberId, Long apiClientId);
}
