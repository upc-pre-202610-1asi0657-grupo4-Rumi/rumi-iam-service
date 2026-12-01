package com.rumi.iam.infrastructure.web;

import com.rumi.iam.application.PlatformAccessDeniedException;
import com.rumi.iam.application.PlatformActor;
import com.rumi.iam.application.PlatformCommunicationService;
import com.rumi.iam.application.PlatformEmailReceipt;
import com.rumi.iam.application.SendPlatformEmailCommand;
import com.rumi.iam.domain.model.Role;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PlatformCommunicationController.class)
class PlatformCommunicationControllerTest {

    private static final UUID STAFF_ID = UUID.fromString("a1a1a1a1-0000-4000-8000-000000000003");
    private static final UUID USER_ID = UUID.fromString("d4e5f6a7-b8c9-4d0e-9f1a-2b3c4d5e6f70");
    private static final UUID MESSAGE_ID = UUID.fromString("5b0e7c2a-1d3f-4a6b-8c9d-0e1f2a3b4c5d");
    private static final String REASON = "Aviso del simulacro nacional (ticket 1350)";
    private static final String PATH = "/api/v1/platform/communications/email";
    private static final byte[] PDF = "%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlatformCommunicationService communications;

    private static MockMultipartHttpServletRequestBuilder email(String role) {
        MockMultipartHttpServletRequestBuilder request = multipart(PATH);
        request.header("X-User-Id", STAFF_ID.toString()).header("X-Role", role);
        return request;
    }

    @Test
    void anAdminSendsAnEmailWithAPdfToAUser() throws Exception {
        when(communications.sendEmail(any(), any())).thenReturn(new PlatformEmailReceipt(MESSAGE_ID, 1));

        mockMvc.perform(email("PLATFORM_ADMIN")
                        .file(new MockMultipartFile("attachment", "Plan.pdf", "application/pdf", PDF))
                        .param("userId", USER_ID.toString())
                        .param("subject", "Simulacro del 5 de diciembre")
                        .param("body", "El viernes hay simulacro.")
                        .param("reason", REASON))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.messageId").value(MESSAGE_ID.toString()))
                .andExpect(jsonPath("$.recipients").value(1));

        ArgumentCaptor<SendPlatformEmailCommand> command = ArgumentCaptor.forClass(SendPlatformEmailCommand.class);
        verify(communications).sendEmail(eq(new PlatformActor(STAFF_ID, Role.PLATFORM_ADMIN)), command.capture());
        assertThat(command.getValue().userId()).isEqualTo(USER_ID);
        assertThat(command.getValue().role()).isNull();
        assertThat(command.getValue().subject()).isEqualTo("Simulacro del 5 de diciembre");
        assertThat(command.getValue().reason()).isEqualTo(REASON);
        assertThat(command.getValue().attachment().filename()).isEqualTo("Plan.pdf");
        assertThat(command.getValue().attachment().contentType()).isEqualTo("application/pdf");
        assertThat(command.getValue().attachment().content()).isEqualTo(PDF);
    }

    @Test
    void anEmailToARoleNeedsNoAttachment() throws Exception {
        when(communications.sendEmail(any(), any())).thenReturn(new PlatformEmailReceipt(MESSAGE_ID, 12));

        mockMvc.perform(email("PLATFORM_ADMIN")
                        .param("role", "RESIDENT")
                        .param("subject", "Corte de agua")
                        .param("body", "Mañana no habrá agua.")
                        .param("reason", REASON))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.recipients").value(12));

        ArgumentCaptor<SendPlatformEmailCommand> command = ArgumentCaptor.forClass(SendPlatformEmailCommand.class);
        verify(communications).sendEmail(any(), command.capture());
        assertThat(command.getValue().role()).isEqualTo(Role.RESIDENT);
        assertThat(command.getValue().attachment()).isNull();
    }

    @Test
    void supportIsForbidden() throws Exception {
        when(communications.sendEmail(any(), any()))
                .thenThrow(new PlatformAccessDeniedException("Only an Admin Rumi can do this"));

        mockMvc.perform(email("PLATFORM_SUPPORT")
                        .param("userId", USER_ID.toString())
                        .param("subject", "Asunto")
                        .param("body", "Cuerpo")
                        .param("reason", REASON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Only an Admin Rumi can do this"));
    }

    @Test
    void aBuildingRoleOrNoIdentityNeverReachesTheService() throws Exception {
        mockMvc.perform(email("ADMINISTRATOR")
                        .param("userId", USER_ID.toString())
                        .param("subject", "Asunto")
                        .param("body", "Cuerpo")
                        .param("reason", REASON))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart(PATH)
                        .param("userId", USER_ID.toString())
                        .param("subject", "Asunto")
                        .param("body", "Cuerpo")
                        .param("reason", REASON))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(communications);
    }

    @Test
    void aMissingFieldOrAnUnknownRoleIsABadRequest() throws Exception {
        mockMvc.perform(email("PLATFORM_ADMIN")
                        .param("userId", USER_ID.toString())
                        .param("body", "Cuerpo")
                        .param("reason", REASON))
                .andExpect(status().isBadRequest());
        mockMvc.perform(email("PLATFORM_ADMIN")
                        .param("role", "EVERYONE")
                        .param("subject", "Asunto")
                        .param("body", "Cuerpo")
                        .param("reason", REASON))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(communications);
    }

    @Test
    void aRejectedAttachmentIsABadRequest() throws Exception {
        when(communications.sendEmail(any(), any()))
                .thenThrow(new IllegalArgumentException("The attachment must be a PDF"));

        mockMvc.perform(email("PLATFORM_ADMIN")
                        .file(new MockMultipartFile("attachment", "foto.png", "image/png", new byte[]{1, 2, 3}))
                        .param("userId", USER_ID.toString())
                        .param("subject", "Asunto")
                        .param("body", "Cuerpo")
                        .param("reason", REASON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The attachment must be a PDF"));
    }
}
