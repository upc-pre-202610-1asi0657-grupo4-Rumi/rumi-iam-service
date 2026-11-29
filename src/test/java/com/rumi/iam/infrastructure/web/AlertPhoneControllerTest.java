package com.rumi.iam.infrastructure.web;

import com.rumi.iam.UserFixtures;
import com.rumi.iam.application.AlertPhoneApplicationService;
import com.rumi.iam.domain.model.AlertPhone;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AlertPhoneController.class)
class AlertPhoneControllerTest {

    private static final String ALERT_PHONE = "/api/v1/users/me/alert-phone";
    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String MOBILE = "+51987654321";
    private static final AlertPhone STORED =
            new AlertPhone(UserFixtures.USER_ID, MOBILE, AlertPhone.CONSENT_VERSION, UserFixtures.CREATED_AT);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AlertPhoneApplicationService alertPhoneService;

    @Test
    void storesTheNumberWithConsentAndAnswersItMasked() throws Exception {
        when(alertPhoneService.consent(UserFixtures.USER_ID, MOBILE, true, AlertPhone.CONSENT_VERSION))
                .thenReturn(STORED);

        mockMvc.perform(put(ALERT_PHONE).header(USER_ID_HEADER, UserFixtures.USER_ID.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body(MOBILE, "true")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maskedPhone").value("+51******321"))
                .andExpect(jsonPath("$.consentVersion").value("sms-emergencia-v1"))
                .andExpect(jsonPath("$.consentedAt").value("2026-10-29T15:00:00Z"))
                .andExpect(content().string(not(containsString(MOBILE))));
    }

    @Test
    void withoutConsentOrWithAnotherFormatItAnswersBadRequest() throws Exception {
        mockMvc.perform(put(ALERT_PHONE).header(USER_ID_HEADER, UserFixtures.USER_ID.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body(MOBILE, "false")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.smsConsent").exists());
        mockMvc.perform(put(ALERT_PHONE).header(USER_ID_HEADER, UserFixtures.USER_ID.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body("999888777", "true")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phone").exists())
                .andExpect(content().string(not(containsString("999888777"))));
        verifyNoInteractions(alertPhoneService);
    }

    @Test
    void readsTheNumberMaskedOrAnswersNotFound() throws Exception {
        when(alertPhoneService.find(UserFixtures.USER_ID)).thenReturn(Optional.of(STORED));
        mockMvc.perform(get(ALERT_PHONE).header(USER_ID_HEADER, UserFixtures.USER_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maskedPhone").value("+51******321"));

        when(alertPhoneService.find(UserFixtures.USER_ID)).thenReturn(Optional.empty());
        mockMvc.perform(get(ALERT_PHONE).header(USER_ID_HEADER, UserFixtures.USER_ID.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value(AlertPhoneNotFoundException.MESSAGE));
    }

    @Test
    void withdrawingTheConsentAnswersNoContent() throws Exception {
        mockMvc.perform(delete(ALERT_PHONE).header(USER_ID_HEADER, UserFixtures.USER_ID.toString()))
                .andExpect(status().isNoContent());

        verify(alertPhoneService).withdraw(UserFixtures.USER_ID);
    }

    @Test
    void withoutTheUserOfTheGatewayItAnswersUnauthorized() throws Exception {
        mockMvc.perform(get(ALERT_PHONE)).andExpect(status().isUnauthorized());
        mockMvc.perform(delete(ALERT_PHONE)).andExpect(status().isUnauthorized());

        verifyNoInteractions(alertPhoneService);
    }

    private static String body(String phone, String consent) {
        return "{\"phone\":\"" + phone + "\",\"smsConsent\":" + consent + ",\"consentVersion\":\""
                + AlertPhone.CONSENT_VERSION + "\"}";
    }
}
