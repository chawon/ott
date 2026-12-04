package com.watchlog.api.repo;

import com.watchlog.api.domain.ChatGptAuthorizationCodeEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface ChatGptAuthorizationCodeRepository extends JpaRepository<ChatGptAuthorizationCodeEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ChatGptAuthorizationCodeEntity> findForUpdateByCode(String code);
}
