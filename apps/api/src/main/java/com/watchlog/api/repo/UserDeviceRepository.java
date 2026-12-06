package com.watchlog.api.repo;

import com.watchlog.api.domain.UserDeviceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserDeviceRepository extends JpaRepository<UserDeviceEntity, UUID> {
    List<UserDeviceEntity> findByUser_IdOrderByCreatedAtAsc(UUID userId);

    Optional<UserDeviceEntity> findByIdAndUser_Id(UUID id, UUID userId);

    @Query(value = """
            select exists (
                select 1 from user_devices d
                where d.id = :deviceId and d.user_id = :userId
                  and (exists (
                      select 1 from chatgpt_oauth_authorization_codes c
                      where c.device_id = d.id and c.user_id = d.user_id
                  )) = :oauthDevice
            )
            """, nativeQuery = true)
    boolean existsForSession(
            @Param("deviceId") UUID deviceId,
            @Param("userId") UUID userId,
            @Param("oauthDevice") boolean oauthDevice
    );

    @Query("""
            select d from UserDeviceEntity d
            where d.user.id = :userId
              and exists (
                  select 1 from ChatGptAuthorizationCodeEntity c
                  where c.deviceId = d.id and c.userId = :userId and c.clientId = :clientId
              )
            order by d.createdAt desc, d.id desc
            """)
    List<UserDeviceEntity> findChatGptDevices(
            @Param("userId") UUID userId, @Param("clientId") String clientId
    );

    int deleteByUser_Id(UUID userId);
}
