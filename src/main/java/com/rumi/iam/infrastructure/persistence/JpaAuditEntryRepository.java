package com.rumi.iam.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.repository.AuditEntryRepository;
import com.rumi.iam.domain.repository.AuditTrail;
import jakarta.persistence.criteria.Predicate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * audit_entries. Writing is idempotent by eventId; reads filter with a JPA specification, newest first.
 */
@Repository
public class JpaAuditEntryRepository implements AuditEntryRepository, AuditTrail {

    private static final TypeReference<Map<String, Object>> DETAILS = new TypeReference<>() {
    };

    private final SpringDataAuditEntryRepository springDataRepository;
    private final ObjectMapper objectMapper;

    public JpaAuditEntryRepository(SpringDataAuditEntryRepository springDataRepository, ObjectMapper objectMapper) {
        this.springDataRepository = springDataRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * A recorded eventId is skipped. Two deliveries of the same event at the same time both pass the check; the
     * unique key stops the second one, whose transaction rolls back (the caller treats it as a duplicate).
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(AuditEntry entry) {
        if (springDataRepository.existsByEventId(entry.eventId())) {
            return;
        }
        try {
            springDataRepository.save(new AuditEntryJpaEntity(entry.id(), entry.eventId(), entry.subjectUserId(),
                    entry.subjectBuildingId(), entry.actorId(), entry.actorRole(), entry.type(), entry.source(),
                    entry.occurredAt(), entry.reason(), objectMapper.writeValueAsString(entry.details())));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot write the details of an audit entry", exception);
        }
    }

    @Override
    public AuditTrail.Page search(AuditTrail.Query query) {
        org.springframework.data.domain.Page<AuditEntryJpaEntity> found = springDataRepository.findAll(specification(query),
                PageRequest.of(query.page(), query.size(),
                        Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"))));
        return new AuditTrail.Page(found.getContent().stream().map(this::toDomain).toList(), query.page(),
                query.size(), found.getTotalElements());
    }

    @Override
    public int deleteOccurredBefore(Instant before) {
        return springDataRepository.deleteOccurredBefore(before);
    }

    private static Specification<AuditEntryJpaEntity> specification(AuditTrail.Query query) {
        return (root, criteria, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query.subjectUserId() != null) {
                predicates.add(builder.equal(root.get("subjectUserId"), query.subjectUserId()));
            }
            if (query.actorId() != null) {
                predicates.add(builder.equal(root.get("actorId"), query.actorId()));
            }
            if (!query.types().isEmpty()) {
                predicates.add(root.get("type").in(query.types()));
            }
            if (query.from() != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("occurredAt"), query.from()));
            }
            if (query.to() != null) {
                predicates.add(builder.lessThan(root.get("occurredAt"), query.to()));
            }
            if (query.platformActionsOnly()) {
                predicates.add(builder.like(root.get("type"), AuditEntry.PLATFORM_TYPE_PREFIX + "%"));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    private AuditEntry toDomain(AuditEntryJpaEntity entity) {
        try {
            return new AuditEntry(entity.getId(), entity.getEventId(), entity.getSubjectUserId(),
                    entity.getSubjectBuildingId(), entity.getActorId(), entity.getActorRole(), entity.getType(),
                    entity.getSource(), entity.getOccurredAt(), entity.getReason(),
                    objectMapper.readValue(entity.getDetails(), DETAILS));
        } catch (JsonProcessingException exception) {
            throw new DataIntegrityViolationException("Unreadable details of audit entry " + entity.getId(), exception);
        }
    }
}
