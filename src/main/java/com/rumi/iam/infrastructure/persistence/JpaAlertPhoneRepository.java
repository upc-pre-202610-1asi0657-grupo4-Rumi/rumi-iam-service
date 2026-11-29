package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.domain.model.AlertPhone;
import com.rumi.iam.domain.repository.AlertPhoneRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaAlertPhoneRepository implements AlertPhoneRepository {

    private final SpringDataAlertPhoneRepository springDataRepository;

    public JpaAlertPhoneRepository(SpringDataAlertPhoneRepository springDataRepository) {
        this.springDataRepository = springDataRepository;
    }

    @Override
    public Optional<AlertPhone> findByUserId(UUID userId) {
        return springDataRepository.findById(userId).map(entity -> new AlertPhone(entity.getUserId(),
                entity.getPhone(), entity.getConsentVersion(), entity.getConsentedAt()));
    }

    @Override
    public AlertPhone save(AlertPhone alertPhone) {
        springDataRepository.save(new AlertPhoneJpaEntity(alertPhone.getUserId(), alertPhone.getPhone(),
                alertPhone.getConsentVersion(), alertPhone.getConsentedAt()));
        return alertPhone;
    }

    @Override
    public void deleteByUserId(UUID userId) {
        springDataRepository.deleteById(userId);
    }
}
