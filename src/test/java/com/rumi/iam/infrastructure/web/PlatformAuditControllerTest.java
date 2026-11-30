package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.AuditTrailApplicationService;
import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.repository.AuditTrail;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PlatformAuditController.class)
class PlatformAuditControllerTest {

    private static final UUID STAFF_ID = UUID.fromString("a1a1a1a1-0000-4000-8000-000000000002");
    private static final UUID USER_ID = UUID.fromString("d4e5f6a7-b8c9-4d0e-9f1a-2b3c4d5e6f70");
    private static final Instant AT = Instant.parse("2026-11-29T15:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuditTrailApplicationService auditTrail;

    @Test
    void supportReadsTheTimelineOfAUser() throws Exception {
        AuditEntry entry = AuditEntry.userAction(USER_ID, Role.RESIDENT, "USER_SIGNED_IN", Map.of(), AT);
        when(auditTrail.timeline(new PlatformActor(STAFF_ID, Role.PLATFORM_SUPPORT), USER_ID,
                Set.of("USER_SIGNED_IN"), AT.minusSeconds(3600), AT.plusSeconds(1), 0, 20))
                .thenReturn(new AuditTrail.Page(List.of(entry), 0, 20, 1));

        mockMvc.perform(as("PLATFORM_SUPPORT", get("/api/v1/platform/audit/users/{id}", USER_ID)
                        .param("types", "USER_SIGNED_IN")
                        .param("from", "2026-11-29T14:00:00Z").param("to", "2026-11-29T15:00:01Z")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].type").value("USER_SIGNED_IN"))
                .andExpect(jsonPath("$.items[0].subjectUserId").value(USER_ID.toString()))
                .andExpect(jsonPath("$.items[0].actorRole").value("RESIDENT"))
                .andExpect(jsonPath("$.items[0].occurredAt").value("2026-11-29T15:00:00Z"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void anAdminFiltersThePlatformActionsByActor() throws Exception {
        UUID actorId = UUID.randomUUID();
        when(auditTrail.platformActions(any(), eq(actorId), eq(null), eq(null), eq(null), eq(null), eq(1), eq(50)))
                .thenReturn(new AuditTrail.Page(List.of(), 1, 50, 0));

        mockMvc.perform(as("PLATFORM_ADMIN", get("/api/v1/platform/audit")
                        .param("actorId", actorId.toString()).param("page", "1").param("size", "50")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.page").value(1));
        verify(auditTrail).platformActions(new PlatformActor(STAFF_ID, Role.PLATFORM_ADMIN), actorId, null, null,
                null, null, 1, 50);
    }

    @Test
    void anInvalidQueryIsABadRequest() throws Exception {
        when(auditTrail.platformActions(any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenThrow(new IllegalArgumentException("size must be between 1 and 100"));

        mockMvc.perform(as("PLATFORM_ADMIN", get("/api/v1/platform/audit").param("size", "500")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as("PLATFORM_ADMIN", get("/api/v1/platform/audit").param("from", "ayer")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aBuildingRoleOrNoIdentityReadsNothing() throws Exception {
        mockMvc.perform(as("ADMINISTRATOR", get("/api/v1/platform/audit/users/{id}", USER_ID)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/platform/audit"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(auditTrail);
        verify(auditTrail, never()).timeline(any(), any(), any(), any(), any(), anyInt(), anyInt());
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", STAFF_ID.toString()).header("X-Role", role);
    }
}
