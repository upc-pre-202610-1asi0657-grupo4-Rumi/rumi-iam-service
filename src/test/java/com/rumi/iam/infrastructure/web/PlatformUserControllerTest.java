package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.PlatformAccessDeniedException;
import com.rumi.iam.application.PlatformAccountService;
import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.domain.model.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PlatformUserController.class)
class PlatformUserControllerTest {

    private static final UUID ADMIN_ID = UUID.fromString("a1a1a1a1-0000-4000-8000-000000000001");
    private static final UUID USER_ID = UUID.fromString("d4e5f6a7-b8c9-4d0e-9f1a-2b3c4d5e6f70");
    private static final String REASON = "The user asked to close every session (ticket 1234)";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlatformAccountService platformAccounts;

    @Test
    void anAdminRevokesTheSessionsWithAReason() throws Exception {
        mockMvc.perform(as("PLATFORM_ADMIN", post("/api/v1/platform/users/{id}/session-revocation", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON + "\"}"))
                .andExpect(status().isNoContent());

        verify(platformAccounts).revokeSessions(new PlatformActor(ADMIN_ID, Role.PLATFORM_ADMIN), USER_ID, REASON);
    }

    @Test
    void aSuspensionNeedsTheConfirmationOfItsTarget() throws Exception {
        mockMvc.perform(as("PLATFORM_ADMIN", post("/api/v1/platform/users/{id}/suspension", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.confirm").exists());
        mockMvc.perform(as("PLATFORM_ADMIN", post("/api/v1/platform/users/{id}/suspension", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON
                                + "\",\"confirm\":true,\"confirmTarget\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("confirmTarget must be the id of the user of the path"));
        verifyNoInteractions(platformAccounts);

        mockMvc.perform(as("PLATFORM_ADMIN", post("/api/v1/platform/users/{id}/suspension", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON
                                + "\",\"confirm\":true,\"confirmTarget\":\"" + USER_ID + "\"}"))
                .andExpect(status().isNoContent());
        verify(platformAccounts).suspend(any(), eq(USER_ID), eq(REASON));
    }

    @Test
    void withoutAReasonNothingHappens() throws Exception {
        mockMvc.perform(as("PLATFORM_ADMIN", delete("/api/v1/platform/users/{id}/suspension", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.reason").exists());
        verifyNoInteractions(platformAccounts);
    }

    @Test
    void supportGetsForbiddenFromTheService() throws Exception {
        doThrow(new PlatformAccessDeniedException("Only an Admin Rumi can do this"))
                .when(platformAccounts).revokeSessions(any(), any(), anyString());

        mockMvc.perform(as("PLATFORM_SUPPORT", post("/api/v1/platform/users/{id}/session-revocation", USER_ID))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aBuildingRoleOrNoIdentityNeverReachesThePlatform() throws Exception {
        for (String role : new String[] {"ADMINISTRATOR", "RESIDENT", ""}) {
            mockMvc.perform(as(role, post("/api/v1/platform/users/{id}/session-revocation", USER_ID))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON + "\"}"))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(post("/api/v1/platform/users/{id}/session-revocation", USER_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + REASON + "\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(platformAccounts);
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", ADMIN_ID.toString()).header("X-Role", role);
    }
}
