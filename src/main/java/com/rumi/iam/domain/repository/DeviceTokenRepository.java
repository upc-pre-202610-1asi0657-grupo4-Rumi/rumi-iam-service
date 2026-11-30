package com.rumi.iam.domain.repository;

import com.rumi.iam.domain.model.DeviceToken;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceTokenRepository {

    Optional<DeviceToken> findByToken(String token);

    List<DeviceToken> findByUserId(UUID userId);

    DeviceToken save(DeviceToken deviceToken);

    void deleteByUserId(UUID userId);
}
