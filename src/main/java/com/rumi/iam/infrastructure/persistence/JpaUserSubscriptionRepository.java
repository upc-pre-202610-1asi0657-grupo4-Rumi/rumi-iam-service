package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.domain.model.UserSubscription;
import com.rumi.iam.domain.repository.UserSubscriptionRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaUserSubscriptionRepository implements UserSubscriptionRepository {

    private final SpringDataUserSubscriptionRepository springDataRepository;

    public JpaUserSubscriptionRepository(SpringDataUserSubscriptionRepository springDataRepository) {
        this.springDataRepository = springDataRepository;
    }

    @Override
    public Optional<UserSubscription> findById(UUID subscriptionId) {
        return springDataRepository.findById(subscriptionId).map(UserSubscriptionJpaEntity::toDomain);
    }

    @Override
    public void save(UserSubscription subscription) {
        springDataRepository.save(new UserSubscriptionJpaEntity(subscription));
    }

    @Override
    public List<UserSubscription> findByUserId(UUID userId) {
        return springDataRepository.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(UserSubscriptionJpaEntity::toDomain).toList();
    }
}
