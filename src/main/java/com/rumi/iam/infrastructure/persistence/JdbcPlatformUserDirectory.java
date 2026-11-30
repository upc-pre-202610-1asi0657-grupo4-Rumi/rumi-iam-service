package com.rumi.iam.infrastructure.persistence;

import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.PlatformUserDirectory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The platform list of users in SQL (T10c): the filters, the order by subscription and the totals are joins and
 * aggregates over users and user_subscriptions, which JPA would only express awkwardly. Every value is a bound
 * parameter; the order comes from an enum, never from the request text.
 */
@Repository
public class JdbcPlatformUserDirectory implements PlatformUserDirectory {

    /** Status at :now: an active support account past its access date is EXPIRED before the job marks it. */
    private static final String STATUS = "CASE WHEN u.status = 'ACTIVE' AND u.access_expires_at IS NOT NULL"
            + " AND u.access_expires_at <= :now THEN 'EXPIRED' ELSE u.status END";
    private static final String ACTIVE_SUBSCRIPTION = "EXISTS (SELECT 1 FROM user_subscriptions s WHERE s.user_id = u.id"
            + " AND s.status = 'ACTIVE' AND s.expires_at > :now)";
    private static final String BEST_SUBSCRIPTION = " LEFT JOIN LATERAL (SELECT s.plan_code, s.expires_at,"
            + " (s.status = 'ACTIVE' AND s.expires_at > :now) AS active FROM user_subscriptions s"
            + " WHERE s.user_id = u.id ORDER BY (s.status = 'ACTIVE' AND s.expires_at > :now) DESC,"
            + " s.expires_at DESC NULLS LAST, s.updated_at DESC LIMIT 1) sub ON true";

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcPlatformUserDirectory(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserPage search(UserQuery query, Instant now) {
        MapSqlParameterSource params = new MapSqlParameterSource("now", timestamp(now));
        String withoutRole = filters(query, params);
        String where = withoutRole + (query.role() == null ? "" : " AND u.role = :role");
        if (query.role() != null) {
            params.addValue("role", query.role().name());
        }
        params.addValue("limit", query.size()).addValue("offset", (long) query.page() * query.size());
        List<UserRow> items = jdbc.query("SELECT u.id, u.full_name, u.email, u.role, " + STATUS + " AS status,"
                        + " u.created_at, u.last_login_at, sub.plan_code, sub.expires_at, coalesce(sub.active, false)"
                        + " AS active FROM users u" + BEST_SUBSCRIPTION + " WHERE " + where
                        + " ORDER BY " + order(query) + ", u.id LIMIT :limit OFFSET :offset",
                params, (rs, row) -> userRow(rs));
        Long total = jdbc.queryForObject("SELECT count(*) FROM users u WHERE " + where, params, Long.class);
        Map<Role, Long> totals = new EnumMap<>(Role.class);
        jdbc.query("SELECT u.role, count(*) FROM users u WHERE " + withoutRole + " GROUP BY u.role", params,
                rs -> {
                    totals.put(Role.valueOf(rs.getString(1)), rs.getLong(2));
                });
        return new UserPage(items, query.page(), query.size(), total == null ? 0 : total, totals);
    }

    @Override
    public Summary summary(Instant now, ZoneId zone, int months) {
        MapSqlParameterSource params = new MapSqlParameterSource("now", timestamp(now));
        Map<Role, Long> byRole = new EnumMap<>(Role.class);
        jdbc.query("SELECT role, count(*) FROM users GROUP BY role", params,
                rs -> {
                    byRole.put(Role.valueOf(rs.getString(1)), rs.getLong(2));
                });
        Map<UserStatus, Long> byStatus = new EnumMap<>(UserStatus.class);
        jdbc.query("SELECT " + STATUS + ", count(*) FROM users u GROUP BY 1", params,
                rs -> {
                    byStatus.put(UserStatus.valueOf(rs.getString(1)), rs.getLong(2));
                });
        YearMonth current = YearMonth.from(now.atZone(zone));
        YearMonth first = current.minusMonths(months - 1L);
        Map<YearMonth, Long> counts = new LinkedHashMap<>();
        for (YearMonth month = first; !month.isAfter(current); month = month.plusMonths(1)) {
            counts.put(month, 0L);
        }
        params.addValue("zone", zone.getId())
                .addValue("from", timestamp(first.atDay(1).atStartOfDay(zone).toInstant()));
        // created_at is UTC; the month is the one of the zone of the request (Lima for the dashboard).
        jdbc.query("SELECT to_char((created_at AT TIME ZONE 'UTC') AT TIME ZONE :zone, 'YYYY-MM'), count(*)"
                        + " FROM users WHERE role IN ('ADMINISTRATOR', 'RESIDENT') AND created_at >= :from GROUP BY 1",
                params, rs -> {
                    YearMonth month = YearMonth.parse(rs.getString(1));
                    long count = rs.getLong(2);
                    counts.computeIfPresent(month, (key, zero) -> count);
                });
        List<MonthCount> signups = new ArrayList<>();
        counts.forEach((month, count) -> signups.add(new MonthCount(month, count)));
        long total = byRole.values().stream().mapToLong(Long::longValue).sum();
        return new Summary(total, byRole, byStatus, signups);
    }

    @Override
    public List<SupportAccount> supportAccounts(Instant now) {
        return jdbc.query("SELECT u.id, u.full_name, u.email, " + STATUS + " AS status, u.access_expires_at,"
                        + " u.last_login_at, u.created_at FROM users u WHERE u.role = 'PLATFORM_SUPPORT'"
                        + " ORDER BY u.access_expires_at DESC, u.id",
                new MapSqlParameterSource("now", timestamp(now)),
                (rs, row) -> new SupportAccount(UUID.fromString(rs.getString("id")), rs.getString("full_name"),
                        rs.getString("email"), UserStatus.valueOf(rs.getString("status")),
                        instant(rs, "access_expires_at"), instant(rs, "last_login_at"), instant(rs, "created_at")));
    }

    private static String filters(UserQuery query, MapSqlParameterSource params) {
        StringBuilder where = new StringBuilder("true");
        if (query.text() != null && !query.text().isBlank()) {
            String pattern = "%" + query.text().trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            where.append(" AND (lower(u.full_name) LIKE :text OR u.email LIKE :text)");
            params.addValue("text", pattern);
        }
        if (query.status() != null) {
            where.append(" AND ").append(STATUS).append(" = :status");
            params.addValue("status", query.status().name());
        }
        if (query.subscribed() != null) {
            where.append(query.subscribed() ? " AND " : " AND NOT ").append(ACTIVE_SUBSCRIPTION);
        }
        return where.toString();
    }

    private static String order(UserQuery query) {
        String direction = query.ascending() ? " ASC" : " DESC";
        return switch (query.sort()) {
            case CREATED_AT -> "u.created_at" + direction;
            case LAST_LOGIN_AT -> "u.last_login_at" + direction + " NULLS LAST";
            case SUBSCRIPTION -> "coalesce(sub.active, false)" + direction + ", sub.expires_at" + direction
                    + " NULLS LAST";
        };
    }

    private static UserRow userRow(ResultSet rs) throws SQLException {
        String planCode = rs.getString("plan_code");
        return new UserRow(UUID.fromString(rs.getString("id")), rs.getString("full_name"), rs.getString("email"),
                Role.valueOf(rs.getString("role")), UserStatus.valueOf(rs.getString("status")),
                instant(rs, "created_at"), instant(rs, "last_login_at"),
                new SubscriptionSummary(rs.getBoolean("active"), planCode, instant(rs, "expires_at")));
    }

    private static Timestamp timestamp(Instant instant) {
        return Timestamp.valueOf(LocalDateTime.ofInstant(instant, ZoneOffset.UTC));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime().toInstant(ZoneOffset.UTC);
    }
}
