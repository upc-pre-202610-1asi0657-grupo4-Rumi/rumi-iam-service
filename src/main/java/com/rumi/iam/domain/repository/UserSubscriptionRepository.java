package com.rumi.iam.domain.repository;

import com.rumi.iam.domain.model.UserSubscription;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserSubscriptionRepository {

    Optional<UserSubscription> findById(UUID subscriptionId);

    void save(UserSubscription subscription);

    List<UserSubscription> findByUserId(UUID userId);
}
