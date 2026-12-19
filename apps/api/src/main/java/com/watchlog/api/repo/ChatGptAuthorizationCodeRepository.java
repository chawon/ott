package com.watchlog.api.repo;

import com.watchlog.api.domain.ChatGptAuthorizationCodeEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ChatGptAuthorizationCodeRepository extends JpaRepository<ChatGptAuthorizationCodeEntity, String> {
    @Query("select c.userId from ChatGptAuthorizationCodeEntity c where c.code = :code and c.clientId = :clientId")
    Optional<UUID> findUserIdForClient(@Param("code") String code, @Param("clientId") String clientId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ChatGptAuthorizationCodeEntity> findForUpdateByCode(String code);
}
