package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.domain.model.AccountState;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.UserStatus;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "users")
public class UserJpaEntity {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(name = "password_hash", nullable = false, length = 60)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_building_ids", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "building_id", nullable = false)
    private Set<UUID> buildingIds = new HashSet<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "access_expires_at")
    private Instant accessExpiresAt;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "platform_admin_slot")
    private Integer platformAdminSlot;

    protected UserJpaEntity() {
    }

    @SuppressWarnings("java:S107")
    public UserJpaEntity(UUID id, String email, String fullName, String passwordHash, Role role,
                         Set<UUID> buildingIds, Instant createdAt, AccountState account) {
        this.id = id;
        this.email = email;
        this.fullName = fullName;
        this.passwordHash = passwordHash;
        this.role = role;
        this.buildingIds = new HashSet<>(buildingIds);
        this.createdAt = createdAt;
        this.status = account.status();
        this.tokenVersion = account.tokenVersion();
        this.lastLoginAt = account.lastLoginAt();
        this.accessExpiresAt = account.accessExpiresAt();
        this.platformAdminSlot = account.platformAdminSlot();
    }

    public AccountState getAccount() {
        return new AccountState(status, tokenVersion, lastLoginAt, accessExpiresAt, platformAdminSlot);
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public Set<UUID> getBuildingIds() {
        return buildingIds;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
