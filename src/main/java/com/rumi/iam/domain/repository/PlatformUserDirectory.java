package com.rumi.iam.domain.repository;

import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.UserStatus;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The reads of the platform list of users (T10c): search with filters and order, totals and the support accounts.
 * The status is the one that applies at {@code now}: an active support account past its date counts as EXPIRED.
 */
public interface PlatformUserDirectory {

    UserPage search(UserQuery query, Instant now);

    Summary summary(Instant now, ZoneId zone, int months);

    List<SupportAccount> supportAccounts(Instant now);

    enum Sort { CREATED_AT, LAST_LOGIN_AT, SUBSCRIPTION }

    /**
     * Every filter is optional (null).
     *
     * @param text       part of the name or of the email, any case
     * @param subscribed true: with an active subscription; false: without one
     */
    record UserQuery(String text, Role role, UserStatus status, Boolean subscribed, Sort sort, boolean ascending,
                     int page, int size) {
    }

    /**
     * @param planCode  of the best subscription of the user (an active one first); null if it never had one
     * @param expiresAt of that subscription; null if it never was paid
     */
    record SubscriptionSummary(boolean active, String planCode, Instant expiresAt) {
    }

    record UserRow(UUID id, String fullName, String email, Role role, UserStatus status, Instant createdAt,
                   Instant lastLoginAt, SubscriptionSummary subscription) {
    }

    /**
     * @param totalsByRole how many users of each role match the filters other than the role (for the tabs)
     */
    record UserPage(List<UserRow> items, int page, int size, long totalElements, Map<Role, Long> totalsByRole) {

        public UserPage {
            items = List.copyOf(items);
            totalsByRole = Map.copyOf(totalsByRole);
        }
    }

    record MonthCount(YearMonth month, long count) {
    }

    /**
     * @param signupsByMonth new ADMINISTRATOR and RESIDENT accounts per month (in the zone of the request), oldest
     *                       first, the current month included; months without sign-ups count 0
     */
    record Summary(long total, Map<Role, Long> byRole, Map<UserStatus, Long> byStatus,
                   List<MonthCount> signupsByMonth) {

        public Summary {
            byRole = Map.copyOf(byRole);
            byStatus = Map.copyOf(byStatus);
            signupsByMonth = List.copyOf(signupsByMonth);
        }
    }

    record SupportAccount(UUID id, String fullName, String email, UserStatus status, Instant accessExpiresAt,
                          Instant lastLoginAt, Instant createdAt) {
    }
}
