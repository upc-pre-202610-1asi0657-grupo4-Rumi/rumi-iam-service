package com.rumi.iam.infrastructure.email;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailTemplatesTest {

    private final EmailTemplates templates = new EmailTemplates();
    private final Map<String, String> values = Map.of(
            "fullName", "Ana <b>Torres</b>",
            "link", "http://localhost:4200/reset-password?lang=es&x=1#token=abc",
            "ttlMinutes", "30",
            "expiresAt", "10:30 del 29/10/2026");

    @Test
    void escapesTheValuesInTheHtmlVersion() {
        EmailTemplates.Rendered rendered = templates.render("password-reset", values);

        assertThat(rendered.html())
                .contains("Hola, Ana &lt;b&gt;Torres&lt;/b&gt;:")
                .contains("href=\"http://localhost:4200/reset-password?lang=es&amp;x=1#token=abc\"")
                .doesNotContain("{{");
        assertThat(rendered.text())
                .contains("Hola, Ana <b>Torres</b>:")
                .contains("http://localhost:4200/reset-password?lang=es&x=1#token=abc")
                .doesNotContain("{{");
    }

    @Test
    void theResetEmailIsInSpanish() {
        EmailTemplates.Rendered rendered = templates.render("password-reset", values);

        assertThat(rendered.text())
                .contains("restablecer la contraseña")
                .contains("vence en 30 minutos (a las 10:30 del 29/10/2026, hora de Lima)")
                .contains("Si no pediste este cambio, ignora este correo");
        assertThat(rendered.html()).contains("<html lang=\"es\">").contains("Elegir una nueva contraseña");
    }

    @Test
    void failsWhenAVariableHasNoValue() {
        assertThatThrownBy(() -> templates.render("password-reset", Map.of("fullName", "Ana")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("No value for {{");
    }
}
