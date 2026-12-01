package com.rumi.iam.application;

import com.rumi.iam.domain.model.AlertPhone;
import com.rumi.iam.domain.repository.AlertPhoneRepository;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

class InMemoryAlertPhoneRepository implements AlertPhoneRepository {

    private final Map<UUID, AlertPhone> phones = new HashMap<>();

    @Override
    public Optional<AlertPhone> findByUserId(UUID userId) {
        return Optional.ofNullable(phones.get(userId));
    }

    @Override
    public AlertPhone save(AlertPhone alertPhone) {
        phones.put(alertPhone.getUserId(), alertPhone);
        return alertPhone;
    }

    @Override
    public void deleteByUserId(UUID userId) {
        phones.remove(userId);
    }
}
