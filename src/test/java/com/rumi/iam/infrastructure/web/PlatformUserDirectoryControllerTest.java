package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.PlatformAccessDeniedException;
import com.rumi.iam.application.PlatformActionConflictException;
import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.application.PlatformUserService;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.PlatformUserDirectory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({PlatformUserDirectoryController.class, PlatformSupportAccountController.class})
class PlatformUserDirectoryControllerTest {

    private static final UUID STAFF_ID = UUID.fromString("a1a1a1a1-0000-4000-8000-000000000003");
    private static final UUID USER_ID = UUID.fromString("d4e5f6a7-b8c9-4d0e-9f1a-2b3c4d5e6f70");
    private static final Instant NOW = Instant.parse("2026-11-29T15:00:00Z");
    private static final String REASON = "Solicitud del usuario por correo (ticket 1290)";
    private static final PlatformActor SUPPORT = new PlatformActor(STAFF_ID, Role.PLATFORM_SUPPORT);
    private static final PlatformActor ADMIN = new PlatformActor(STAFF_ID, Role.PLATFORM_ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlatformUserService platformUsers;

    @MockitoBean
    private Clock clock;

    @Test
    void listsWithFiltersAndOrder() throws Exception {
        PlatformUserDirectory.UserRow row = new PlatformUserDirectory.UserRow(USER_ID, "Ana Torres",
                "ana.torres@rumi.pe", Role.ADMINISTRATOR, UserStatus.ACTIVE, NOW, null,
                new PlatformUserDirectory.SubscriptionSummary(true, "MONTHLY", NOW.plusSeconds(86_400)));
        when(platformUsers.list(SUPPORT, new PlatformUserDirectory.UserQuery("ana", Role.ADMINISTRATOR, null, true,
                PlatformUserDirectory.Sort.SUBSCRIPTION, true, 0, 10)))
                .thenReturn(new PlatformUserDirectory.UserPage(List.of(row), 0, 10, 1,
                        Map.of(Role.ADMINISTRATOR, 1L, Role.RESIDENT, 3L)));

        mockMvc.perform(as("PLATFORM_SUPPORT", get("/api/v1/platform/users").param("q", "ana")
                        .param("role", "ADMINISTRATOR").param("subscribed", "true").param("sort", "subscription")
                        .param("dir", "asc").param("size", "10")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].email").value("ana.torres@rumi.pe"))
                .andExpect(jsonPath("$.items[0].subscription.planCode").value("MONTHLY"))
                .andExpect(jsonPath("$.items[0].subscription.active").value(true))
                .andExpect(jsonPath("$.totalsByRole.RESIDENT").value(3))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void anUnknownSortOrDirectionIsABadRequest() throws Exception {
        mockMvc.perform(as("PLATFORM_SUPPORT", get("/api/v1/platform/users").param("sort", "email")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as("PLATFORM_SUPPORT", get("/api/v1/platform/users").param("dir", "up")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theSummaryHasTheSignUpsOfEachMonth() throws Exception {
        when(platformUsers.summary(SUPPORT)).thenReturn(new PlatformUserDirectory.Summary(5,
                Map.of(Role.RESIDENT, 4L, Role.ADMINISTRATOR, 1L), Map.of(UserStatus.ACTIVE, 5L),
                List.of(new PlatformUserDirectory.MonthCount(YearMonth.of(2026, 10), 0),
                        new PlatformUserDirectory.MonthCount(YearMonth.of(2026, 11), 5))));

        mockMvc.perform(as("PLATFORM_SUPPORT", get("/api/v1/platform/users/summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.byRole.RESIDENT").value(4))
                .andExpect(jsonPath("$.signupsByMonth[1].month").value("2026-11"))
                .andExpect(jsonPath("$.signupsByMonth[1].count").value(5));
    }

    @Test
    void theDetailHasNoPassword() throws Exception {
        User user = new User(USER_ID, new EmailAddress("ana.torres@rumi.pe"), "Ana Torres", "secret-hash",
                Role.ADMINISTRATOR, Set.of(), NOW);
        when(clock.instant()).thenReturn(NOW);
        when(platformUsers.detail(SUPPORT, USER_ID)).thenReturn(new PlatformUserService.UserDetail(user,
                UserStatus.ACTIVE, List.of(), Optional.of("+51******321")));

        mockMvc.perform(as("PLATFORM_SUPPORT", get("/api/v1/platform/users/{id}", USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertPhone").value("+51******321"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void anAdminCreatesAUserAndASupportAccount() throws Exception {
        User created = User.invite(USER_ID, new EmailAddress("carla.rojas@rumi.pe"), "Carla Rojas", Role.RESIDENT,
                "hash", NOW);
        when(platformUsers.createUser(ADMIN, "carla.rojas@rumi.pe", "Carla Rojas", Role.RESIDENT, REASON))
                .thenReturn(created);

        mockMvc.perform(as("PLATFORM_ADMIN", post("/api/v1/platform/users")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"carla.rojas@rumi.pe\",\"fullName\":\"Carla Rojas\",\"role\":\"RESIDENT\","
                                + "\"reason\":\"" + REASON + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_ACTIVATION"));
        mockMvc.perform(as("PLATFORM_ADMIN", post("/api/v1/platform/support-accounts"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"s@rumi.pe\",\"fullName\":\"Soporte\",\"reason\":\"" + REASON + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.accessExpiresAt").exists());
    }

    @Test
    void writesNeedAReasonAndTheDestructiveOnesTheirTarget() throws Exception {
        mockMvc.perform(as("PLATFORM_SUPPORT", patch("/api/v1/platform/users/{id}", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fullName\":\"Ana\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as("PLATFORM_ADMIN", patch("/api/v1/platform/users/{id}/role", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"RESIDENT\",\"reason\":\"" + REASON
                                + "\",\"confirm\":true,\"confirmTarget\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isBadRequest());
        verify(platformUsers, never()).changeRole(any(), any(), any(), any());

        mockMvc.perform(as("PLATFORM_ADMIN", post("/api/v1/platform/users/{id}/anonymization", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON
                                + "\",\"confirm\":true,\"confirmTarget\":\"" + USER_ID + "\"}"))
                .andExpect(status().isNoContent());
        verify(platformUsers).anonymize(ADMIN, USER_ID, REASON);
    }

    @Test
    void linksAreAcceptedAndConflictsAnswered409() throws Exception {
        mockMvc.perform(as("PLATFORM_SUPPORT", post("/api/v1/platform/users/{id}/password-reset", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON + "\"}"))
                .andExpect(status().isAccepted());
        doThrow(new PlatformActionConflictException("The account is not pending activation"))
                .when(platformUsers).resendActivation(SUPPORT, USER_ID, REASON);
        mockMvc.perform(as("PLATFORM_SUPPORT", post("/api/v1/platform/users/{id}/activation", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON + "\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void supportDoesNotListTheSupportAccounts() throws Exception {
        when(platformUsers.supportAccounts(SUPPORT)).thenThrow(new PlatformAccessDeniedException("Only an admin"));
        when(platformUsers.supportAccounts(ADMIN)).thenReturn(List.of(new PlatformUserDirectory.SupportAccount(
                USER_ID, "Lucia Paredes", "soporte.lucia@rumi.pe", UserStatus.ACTIVE, NOW.plusSeconds(3600), null,
                NOW)));

        mockMvc.perform(as("PLATFORM_SUPPORT", get("/api/v1/platform/support-accounts")))
                .andExpect(status().isForbidden());
        mockMvc.perform(as("PLATFORM_ADMIN", get("/api/v1/platform/support-accounts")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].accessExpiresAt").value("2026-11-29T16:00:00Z"))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", STAFF_ID.toString()).header("X-Role", role);
    }
}
