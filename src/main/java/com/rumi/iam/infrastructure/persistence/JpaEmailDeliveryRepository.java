package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.domain.model.EmailDelivery;
import com.rumi.iam.domain.repository.EmailDeliveryRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class JpaEmailDeliveryRepository implements EmailDeliveryRepository {

    private final SpringDataEmailDeliveryRepository springDataRepository;

    public JpaEmailDeliveryRepository(SpringDataEmailDeliveryRepository springDataRepository) {
        this.springDataRepository = springDataRepository;
    }

    @Override
    public boolean createIfAbsent(EmailDelivery delivery) {
        try {
            springDataRepository.saveAndFlush(EmailDeliveryJpaEntity.fromDomain(delivery, true));
            return true;
        } catch (DataIntegrityViolationException alreadyThere) {
            return false;
        }
    }

    @Override
    public EmailDelivery update(EmailDelivery delivery) {
        return springDataRepository.saveAndFlush(EmailDeliveryJpaEntity.fromDomain(delivery, false)).toDomain();
    }

    @Override
    public Optional<EmailDelivery> findByIdempotencyKey(String idempotencyKey) {
        return springDataRepository.findById(idempotencyKey).map(EmailDeliveryJpaEntity::toDomain);
    }
}
