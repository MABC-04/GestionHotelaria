package com.hotel.pms.pago;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.hotel.pms.comun.CredencialPublicaException;

@DisplayName("S5.2: frontera Stripe Checkout y webhook")
class StripeCheckoutTestAdapterTest {
    private static final Instant AHORA = Instant.parse("2026-11-30T12:00:00Z");
    private static final String SECRETO = "whsec_prueba_aislada";

    @Test
    @DisplayName("rechaza cualquier clave live antes de construir el cliente")
    void rechazaClaveLive() {
        assertThrows(IllegalStateException.class, () -> adaptador(
                "sk_live_no_permitida", SECRETO));
    }

    @Test
    @DisplayName("el simulador es idempotente y solo devuelve una URL alojada")
    void simuladorIdempotente() {
        StripeCheckoutTestAdapter adaptador = adaptador("", SECRETO);

        var primera = adaptador.crear(
                "misma-clave", new BigDecimal("125.30"), "USD", "interna-1");
        var segunda = adaptador.crear(
                "misma-clave", new BigDecimal("125.30"), "USD", "interna-1");

        assertEquals(primera, segunda);
        assertTrue(primera.referencia().startsWith("cs_test_sim_"));
        assertTrue(primera.url().startsWith("https://checkout.stripe.test/"));
    }

    @Test
    @DisplayName("acepta HMAC vigente y rechaza firma alterada, vieja o ausente")
    void verificaFirmaYVentanaTemporal() {
        StripeCheckoutTestAdapter adaptador = adaptador("", SECRETO);
        String cuerpo = "{\"id\":\"evt_1\",\"livemode\":false}";
        long instante = AHORA.getEpochSecond();
        String firma = "t=" + instante + ",v1=" + hmac(instante + "." + cuerpo);

        assertDoesNotThrow(() -> adaptador.verificarFirma(cuerpo, firma));
        assertThrows(CredencialPublicaException.class,
                () -> adaptador.verificarFirma(cuerpo, "t=" + instante + ",v1=00"));
        long vieja = AHORA.minusSeconds(301).getEpochSecond();
        assertThrows(CredencialPublicaException.class,
                () -> adaptador.verificarFirma(cuerpo,
                        "t=" + vieja + ",v1=" + hmac(vieja + "." + cuerpo)));
        assertThrows(CredencialPublicaException.class,
                () -> adaptador.verificarFirma(cuerpo, null));
    }

    @Test
    @DisplayName("sin secreto configurado ningún webhook puede confirmar pagos")
    void exigeSecretoWebhook() {
        assertThrows(CredencialPublicaException.class,
                () -> adaptador("", "").verificarFirma("{}", "t=1,v1=00"));
    }

    private static StripeCheckoutTestAdapter adaptador(String clave, String secreto) {
        return new StripeCheckoutTestAdapter(clave, secreto,
                "https://pms.invalid/resultado#exito",
                "https://pms.invalid/resultado#cancelado",
                RestClient.builder(), Clock.fixed(AHORA, ZoneOffset.UTC));
    }

    private static String hmac(String carga) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(
                    SECRETO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(
                    mac.doFinal(carga.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException ex) {
            throw new AssertionError(ex);
        }
    }
}
