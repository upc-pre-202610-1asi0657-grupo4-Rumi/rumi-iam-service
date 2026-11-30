package com.rumi.iam.infrastructure.web.dto;

import com.rumi.iam.domain.repository.PlatformUserDirectory;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Totals of users for the summary of the platform (T10c). */
public record UserSummaryResponse(
        long total,
        Map<String, Long> byRole,
        @Schema(description = "Status that applies now: an active support account past its date counts as EXPIRED")
        Map<String, Long> byStatus,
        @Schema(description = "New ADMINISTRATOR and RESIDENT accounts per month, Lima time, the last 12 months "
                + "(the current one included), oldest first; months without sign-ups count 0")
        List<Month> signupsByMonth
) {

    public static UserSummaryResponse of(PlatformUserDirectory.Summary summary) {
        Map<String, Long> byRole = new TreeMap<>();
        summary.byRole().forEach((role, count) -> byRole.put(role.name(), count));
        Map<String, Long> byStatus = new TreeMap<>();
        summary.byStatus().forEach((status, count) -> byStatus.put(status.name(), count));
        return new UserSummaryResponse(summary.total(), byRole, byStatus, summary.signupsByMonth().stream()
                .map(month -> new Month(month.month().toString(), month.count())).toList());
    }

    @Schema(name = "SignupsMonth")
    public record Month(@Schema(example = "2026-11") String month, @Schema(example = "14") long count) {
    }
}
