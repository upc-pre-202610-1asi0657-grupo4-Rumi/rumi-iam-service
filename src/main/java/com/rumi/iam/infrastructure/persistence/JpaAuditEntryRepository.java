package com.rumi.iam.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.repository.AuditEntryRepository;
import org.springframework.stereotype.Repository;

@Repository
public class JpaAuditEntryRepository implements AuditEntryRepository {

    private final SpringDataAuditEntryRepository springDataRepository;
    private final ObjectMapper objectMapper;

    public JpaAuditEntryRepository(SpringDataAuditEntryRepository springDataRepository, ObjectMapper objectMapper) {
        this.springDataRepository = springDataRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public void add(AuditEntry entry) {
        try {
            springDataRepository.save(new AuditEntryJpaEntity(entry.id(), entry.eventId(), entry.subjectUserId(),
                    entry.subjectBuildingId(), entry.actorId(), entry.actorRole(), entry.type(), entry.source(),
                    entry.occurredAt(), entry.reason(), objectMapper.writeValueAsString(entry.details())));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot write the details of an audit entry", exception);
        }
    }
}
