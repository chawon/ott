package com.watchlog.api.repo;

import com.watchlog.api.domain.FeedbackMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FeedbackMessageRepository extends JpaRepository<FeedbackMessageEntity, UUID> {
    List<FeedbackMessageEntity> findByThread_IdOrderByCreatedAtAscIdAsc(UUID threadId);
    Optional<FeedbackMessageEntity> findByThread_IdAndClientMessageId(UUID threadId, UUID clientMessageId);
}
