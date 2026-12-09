package com.webliix.security.repository;

import com.webliix.security.entity.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserSessionRepository extends JpaRepository<UserSession, Long> {

    Optional<UserSession> findBySessionId(String sessionId);

    List<UserSession> findByUserIdAndRevokedFalseOrderByLastActiveAtDesc(Long userId);

    List<UserSession> findTop20ByUserIdOrderByLoginAtDesc(Long userId);
}
