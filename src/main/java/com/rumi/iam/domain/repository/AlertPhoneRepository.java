package com.rumi.iam.domain.repository;

import com.rumi.iam.domain.model.AlertPhone;

import java.util.Optional;
import java.util.UUID;

public interface AlertPhoneRepository {

    Optional<AlertPhone> findByUserId(UUID userId);

    AlertPhone save(AlertPhone alertPhone);

    void deleteByUserId(UUID userId);
}
