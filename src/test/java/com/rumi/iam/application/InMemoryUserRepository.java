package com.rumi.iam.application;

import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.UserRepository;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

class InMemoryUserRepository implements UserRepository {

    private final Map<UUID, User> users = new LinkedHashMap<>();

    @Override
    public Optional<User> findById(UUID id) {
        return Optional.ofNullable(users.get(id));
    }

    @Override
    public Optional<User> findByEmail(EmailAddress email) {
        return users.values().stream().filter(user -> user.getEmail().equals(email)).findFirst();
    }

    @Override
    public boolean existsByEmail(EmailAddress email) {
        return findByEmail(email).isPresent();
    }

    @Override
    public User save(User user) {
        users.put(user.getId(), user);
        return user;
    }

    List<User> all() {
        return List.copyOf(users.values());
    }

    @Override
    public Set<Integer> usedPlatformAdminSlots() {
        return users.values().stream().map(user -> user.getAccount().platformAdminSlot())
                .filter(Objects::nonNull).collect(Collectors.toSet());
    }

    @Override
    public List<User> findSupportAccountsToExpire(Instant now) {
        return users.values().stream()
                .filter(user -> user.getRole() == Role.PLATFORM_SUPPORT)
                .filter(user -> user.getAccount().status() == UserStatus.ACTIVE)
                .filter(user -> !user.getAccount().accessExpiresAt().isAfter(now))
                .toList();
    }

    @Override
    public List<User> findWithRevokedTokens() {
        return users.values().stream().filter(user -> user.getAccount().tokenVersion() > 0).toList();
    }
}
