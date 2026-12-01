package com.rumi.iam.domain.model;

import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * A user of Rumi, root of the aggregate that also holds its {@link PasswordResetToken}s and {@link DeviceToken}s.
 * Only the hash of the password is ever held here. Its {@link AccountState} says whether it may sign in and which
 * version of tokens is valid: raising the version (revoking the sessions, suspending, expiring) makes every token
 * already issued stop working at the gateway.
 */
public final class User {

    public static final int MAX_FULL_NAME_LENGTH = 100;
    /** The name an anonymized user keeps (Ley 29733): its UUID stays as the anonymous id. */
    public static final String ANONYMIZED_NAME = "Usuario eliminado";
    /** Domain of the emails of anonymized users; .invalid can never be delivered (RFC 2606). */
    public static final String ANONYMIZED_EMAIL_DOMAIN = "anon.rumi.invalid";

    private final UUID id;
    private final EmailAddress email;
    private final String fullName;
    private final String passwordHash;
    private final Role role;
    private final Set<UUID> buildingIds;
    private final Instant createdAt;
    private final AccountState account;

    /** An active user that never signed in. */
    public User(UUID id, EmailAddress email, String fullName, String passwordHash, Role role,
                Set<UUID> buildingIds, Instant createdAt) {
        this(id, email, fullName, passwordHash, role, buildingIds, createdAt, AccountState.active());
    }

    @SuppressWarnings("java:S107")
    public User(UUID id, EmailAddress email, String fullName, String passwordHash, Role role,
                Set<UUID> buildingIds, Instant createdAt, AccountState account) {
        this.id = Objects.requireNonNull(id, "User id is required");
        this.email = Objects.requireNonNull(email, "User email is required");
        this.fullName = requireFullName(fullName);
        this.passwordHash = requirePasswordHash(passwordHash);
        this.role = Objects.requireNonNull(role, "User role is required");
        this.buildingIds = buildingIds == null ? Set.of() : Set.copyOf(buildingIds);
        this.createdAt = Objects.requireNonNull(createdAt, "User creation time is required");
        this.account = Objects.requireNonNull(account, "Account state is required");
        if ((role == Role.PLATFORM_ADMIN) != (account.platformAdminSlot() != null)) {
            throw new IllegalArgumentException("A platform administrator, and only one, takes a slot (1 or 2)");
        }
        if ((role == Role.PLATFORM_SUPPORT) != (account.accessExpiresAt() != null)) {
            throw new IllegalArgumentException("A platform support account, and only one, has an access expiry date");
        }
        if (role.isPlatform() && !this.buildingIds.isEmpty()) {
            throw new IllegalArgumentException("The staff of Rumi belongs to no building");
        }
    }

    /**
     * A PLATFORM_ADMIN ("Admin Rumi") in one of the two slots. Never created by sign-up: only by the bootstrap of the
     * service.
     */
    public static User registerPlatformAdmin(UUID id, EmailAddress email, String fullName, String passwordHash,
                                             int slot, Instant createdAt) {
        return new User(id, email, fullName, passwordHash, Role.PLATFORM_ADMIN, Set.of(), createdAt,
                new AccountState(UserStatus.ACTIVE, 0, null, null, slot));
    }

    /**
     * A PLATFORM_SUPPORT ("Soporte Rumi") account, which may be used until {@code accessExpiresAt}.
     */
    public static User registerPlatformSupport(UUID id, EmailAddress email, String fullName, String passwordHash,
                                               Instant accessExpiresAt, Instant createdAt) {
        Objects.requireNonNull(accessExpiresAt, "A support account needs an access expiry date");
        if (!accessExpiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("The access of a support account must end in the future");
        }
        return new User(id, email, fullName, passwordHash, Role.PLATFORM_SUPPORT, Set.of(), createdAt,
                new AccountState(UserStatus.ACTIVE, 0, null, accessExpiresAt, null));
    }

    /**
     * Registers a new administrator (US01). It has no buildings until it registers or is linked to one.
     */
    public static User registerAdministrator(UUID id, EmailAddress email, String fullName, String passwordHash,
                                             Instant createdAt) {
        return new User(id, email, fullName, passwordHash, Role.ADMINISTRATOR, Set.of(), createdAt);
    }

    /**
     * Registers a new resident. It has no buildings: it joins one only by accepting an invitation of the
     * building's administrator (ResidentJoinedBuilding), so until then it reaches no building data.
     */
    public static User registerResident(UUID id, EmailAddress email, String fullName, String passwordHash,
                                        Instant createdAt) {
        return new User(id, email, fullName, passwordHash, Role.RESIDENT, Set.of(), createdAt);
    }

    /**
     * An ADMINISTRATOR or RESIDENT created by a PLATFORM_ADMIN (T10c). It cannot sign in (PENDING_ACTIVATION) until
     * it chooses its password with the activation link; {@code unusablePasswordHash} is the hash of a random secret
     * nobody knows.
     */
    public static User invite(UUID id, EmailAddress email, String fullName, Role role, String unusablePasswordHash,
                              Instant createdAt) {
        if (role != Role.ADMINISTRATOR && role != Role.RESIDENT) {
            throw new IllegalArgumentException("Only an ADMINISTRATOR or a RESIDENT is created this way");
        }
        return new User(id, email, fullName, unusablePasswordHash, role, Set.of(), createdAt,
                new AccountState(UserStatus.PENDING_ACTIVATION, 0, null, null, null));
    }

    /**
     * A PLATFORM_SUPPORT account created by a PLATFORM_ADMIN (T10c): pending activation, like {@link #invite}, and
     * usable only until {@code accessExpiresAt}.
     */
    public static User inviteSupport(UUID id, EmailAddress email, String fullName, String unusablePasswordHash,
                                     Instant accessExpiresAt, Instant createdAt) {
        Objects.requireNonNull(accessExpiresAt, "A support account needs an access expiry date");
        if (!accessExpiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("The access of a support account must end in the future");
        }
        return new User(id, email, fullName, unusablePasswordHash, Role.PLATFORM_SUPPORT, Set.of(), createdAt,
                new AccountState(UserStatus.PENDING_ACTIVATION, 0, null, accessExpiresAt, null));
    }

    /** The user chose its password with the activation link: it may sign in. */
    public User activate() {
        if (account.status() != UserStatus.PENDING_ACTIVATION) {
            throw new IllegalStateException("Only an account pending activation can be activated");
        }
        return with(account.withStatus(UserStatus.ACTIVE));
    }

    /** The same user with another full name (corrected by the staff of Rumi). */
    public User rename(String newFullName) {
        requireNotDeleted();
        return new User(id, email, newFullName, passwordHash, role, buildingIds, createdAt, account);
    }

    /**
     * ADMINISTRATOR to RESIDENT or back (T10c). Only for a user without buildings: in a building the role is what the
     * user is there (its administrator or a resident), so it changes with the building, not here. Its tokens stop
     * working, since they carry the old role.
     */
    public User changeRole(Role newRole) {
        requireNotDeleted();
        boolean buildingRoles = (role == Role.ADMINISTRATOR || role == Role.RESIDENT)
                && (newRole == Role.ADMINISTRATOR || newRole == Role.RESIDENT);
        if (!buildingRoles) {
            throw new IllegalStateException("Only ADMINISTRATOR and RESIDENT can be changed into each other");
        }
        if (newRole == role) {
            throw new IllegalStateException("The user already has that role");
        }
        if (!buildingIds.isEmpty()) {
            throw new IllegalStateException("The user belongs to a building: its role there changes with the building");
        }
        return new User(id, email, fullName, passwordHash, newRole, buildingIds, createdAt,
                account.withNewTokenVersion());
    }

    /**
     * Deletes the personal data of the user (Ley 29733) and keeps its UUID as the anonymous id, which is all the audit
     * log, the payments and the alerts hold: the email becomes {@code deleted+<uuid>@anon.rumi.invalid}, the name
     * {@value #ANONYMIZED_NAME}, the password unusable, it leaves its buildings and its tokens stop working. The staff
     * of Rumi is not anonymized this way.
     */
    public User anonymize(String unusablePasswordHash) {
        requireNotDeleted();
        if (role.isPlatform()) {
            throw new IllegalStateException("The staff of Rumi is not anonymized");
        }
        return new User(id, new EmailAddress("deleted+" + id + "@" + ANONYMIZED_EMAIL_DOMAIN), ANONYMIZED_NAME,
                unusablePasswordHash, role, Set.of(), createdAt,
                account.withStatus(UserStatus.DELETED).withNewTokenVersion());
    }

    /**
     * Returns the same user with a new password hash (US03). The user itself is not changed.
     */
    public User withPasswordHash(String newPasswordHash) {
        return new User(id, email, fullName, newPasswordHash, role, buildingIds, createdAt, account);
    }

    /**
     * Returns the same user linked to one more building, which the next token carries in buildingIds.
     * Linking a building the user already has returns an equal user.
     */
    public User linkBuilding(UUID buildingId) {
        Objects.requireNonNull(buildingId, "Building id is required");
        Set<UUID> linked = new HashSet<>(buildingIds);
        linked.add(buildingId);
        return new User(id, email, fullName, passwordHash, role, linked, createdAt, account);
    }

    /**
     * The status that applies at {@code now}: an ACTIVE support account past its access expiry date is EXPIRED even
     * before the expiry job marks it.
     */
    public UserStatus statusAt(Instant now) {
        if (account.status() == UserStatus.ACTIVE && account.accessExpiresAt() != null
                && !now.isBefore(account.accessExpiresAt())) {
            return UserStatus.EXPIRED;
        }
        return account.status();
    }

    /** Whether the user may sign in and keep its tokens at {@code now}. */
    public boolean isActiveAt(Instant now) {
        return statusAt(now) == UserStatus.ACTIVE;
    }

    /** The same user after a password sign-in at {@code now}. */
    public User signedInAt(Instant now) {
        return with(account.withLastLogin(now));
    }

    /** The same user with a new token version: every token already issued stops working. */
    public User revokeSessions() {
        return with(account.withNewTokenVersion());
    }

    /** Suspended by a PLATFORM_ADMIN; its tokens stop working at once. */
    public User suspend() {
        if (account.status() == UserStatus.SUSPENDED) {
            throw new IllegalStateException("The user is already suspended");
        }
        requireNotDeleted();
        return with(account.withStatus(UserStatus.SUSPENDED).withNewTokenVersion());
    }

    /** Active again after a suspension. */
    public User reactivate() {
        if (account.status() != UserStatus.SUSPENDED) {
            throw new IllegalStateException("Only a suspended user can be reactivated");
        }
        return with(account.withStatus(UserStatus.ACTIVE));
    }

    /** A support account whose access ended; its tokens stop working at once. */
    public User expire() {
        if (role != Role.PLATFORM_SUPPORT || account.status() != UserStatus.ACTIVE) {
            throw new IllegalStateException("Only an active support account expires");
        }
        return with(account.withStatus(UserStatus.EXPIRED).withNewTokenVersion());
    }

    private void requireNotDeleted() {
        if (account.status() == UserStatus.DELETED) {
            throw new IllegalStateException("The user was deleted");
        }
    }

    private User with(AccountState newAccount) {
        return new User(id, email, fullName, passwordHash, role, buildingIds, createdAt, newAccount);
    }

    public boolean belongsTo(UUID buildingId) {
        return buildingIds.contains(buildingId);
    }

    public UUID getId() {
        return id;
    }

    public EmailAddress getEmail() {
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

    public AccountState getAccount() {
        return account;
    }

    @Override
    public String toString() {
        return "User[id=" + id + ", role=" + role + "]";
    }

    private static String requireFullName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Full name is required");
        }
        String trimmed = fullName.trim();
        if (trimmed.length() > MAX_FULL_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "Full name must have at most " + MAX_FULL_NAME_LENGTH + " characters");
        }
        return trimmed;
    }

    private static String requirePasswordHash(String passwordHash) {
        if (passwordHash == null || passwordHash.isBlank()) {
            throw new IllegalArgumentException("Password hash is required");
        }
        return passwordHash;
    }
}
