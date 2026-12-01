package com.rumi.iam.infrastructure.notification;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetup;
import com.rumi.iam.PostgresTestContainer;
import jakarta.mail.BodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.net.ServerSocket;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole path with the SMTP adapter against an in-process SMTP server: forgot-password stores the token,
 * the email leaves after the commit with the link in the fragment, the link resets the password, and neither the
 * token nor the address reaches the logs.
 */
@SpringBootTest(properties = "rumi.email.provider=smtp")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresTestContainer.class)
@ExtendWith(OutputCaptureExtension.class)
class PasswordResetEmailIntegrationTest {

    static final int SMTP_PORT = freePort();
    static final Pattern LINK = Pattern.compile("http://localhost:4200/reset-password#token=([A-Za-z0-9_-]+)");

    @RegisterExtension
    static final GreenMailExtension SMTP = new GreenMailExtension(new ServerSetup(SMTP_PORT, "127.0.0.1", "smtp"))
            .withConfiguration(GreenMailConfiguration.aConfig().withDisabledAuthentication());

    @DynamicPropertySource
    static void smtp(DynamicPropertyRegistry registry) {
        registry.add("rumi.email.smtp.host", () -> "127.0.0.1");
        registry.add("rumi.email.smtp.port", () -> SMTP_PORT);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String email;

    @BeforeEach
    void registerUser() throws Exception {
        email = "reset." + UUID.randomUUID() + "@rumi.pe";
        mockMvc.perform(post("/api/v1/authentication/sign-up").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Sismo-Seguro-2026\","
                                + "\"fullName\":\"Ana Torres\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void emailsTheLinkAfterTheCommitAndTheLinkResetsThePassword(CapturedOutput output) throws Exception {
        forgotPassword(email);

        assertThat(SMTP.waitForIncomingEmail(5000, 1)).isTrue();
        MimeMessage received = SMTP.getReceivedMessages()[0];
        assertThat(received.getSubject()).isEqualTo("Restablece tu contraseña de Rumi");
        assertThat(received.getAllRecipients()[0].toString()).isEqualTo(email);
        Matcher link = LINK.matcher(plainText(received));
        assertThat(link.find()).as("the email holds the link with #token=").isTrue();
        String rawToken = link.group(1);

        mockMvc.perform(post("/api/v1/authentication/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\",\"newPassword\":\"Nueva-Clave-Sismo-2026\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/authentication/sign-in").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Nueva-Clave-Sismo-2026\"}"))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM email_deliveries WHERE idempotency_key = (SELECT 'password-reset:' || t.id "
                        + "FROM password_reset_tokens t JOIN users u ON u.id = t.user_id WHERE u.email = ?)",
                String.class, email)).isEqualTo("SENT");
        // GreenMail (the test SMTP server, not Rumi) logs the mailboxes it creates; Rumi's own lines must not.
        String rumiLog = output.getOut().lines()
                .filter(line -> !line.contains("c.icegreen.greenmail"))
                .collect(Collectors.joining("\n"));
        assertThat(rumiLog).doesNotContain(rawToken).doesNotContain(email).contains("r***@rumi.pe");
    }

    @Test
    void anUnknownEmailGetsTheSameAnswerAndNoEmail() throws Exception {
        forgotPassword("nobody." + UUID.randomUUID() + "@rumi.pe");

        assertThat(SMTP.waitForIncomingEmail(1000, 1)).isFalse();
    }

    @Test
    void theFourthRequestWithinAnHourSendsNoEmail() throws Exception {
        for (int request = 0; request < 4; request++) {
            forgotPassword(email);
        }

        assertThat(SMTP.waitForIncomingEmail(5000, 3)).isTrue();
        assertThat(SMTP.waitForIncomingEmail(1000, 4)).isFalse();
    }

    private void forgotPassword(String address) throws Exception {
        mockMvc.perform(post("/api/v1/authentication/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + address + "\"}"))
                .andExpect(status().isAccepted());
    }

    /** The decoded text/plain part (the raw MIME body is quoted-printable). */
    private static String plainText(MimeMessage message) throws Exception {
        String text = plainText((MimeMultipart) message.getContent());
        if (text == null) {
            throw new AssertionError("The email has no text/plain part");
        }
        return text;
    }

    private static String plainText(MimeMultipart parts) throws Exception {
        for (int index = 0; index < parts.getCount(); index++) {
            BodyPart part = parts.getBodyPart(index);
            if (part.isMimeType("text/plain")) {
                return (String) part.getContent();
            }
            if (part.getContent() instanceof MimeMultipart nested && plainText(nested) != null) {
                return plainText(nested);
            }
        }
        return null;
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
