package com.hotel.pms.pago;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import com.hotel.pms.comun.CredencialPublicaException;

/**
 * Stripe Checkout alojado. Sin PMS_STRIPE_CLAVE_TEST usa un simulador; nunca
 * acepta claves live ni datos de tarjeta.
 */
@Component
public class StripeCheckoutTestAdapter implements ProveedorCheckout {
    private final String clave;
    private final String secretoWebhook;
    private final String urlExito;
    private final String urlCancelacion;
    private final RestClient http;
    private final Clock reloj;

    public StripeCheckoutTestAdapter(
            @Value("${pms.stripe.clave-test:}") String clave,
            @Value("${pms.stripe.secreto-webhook:}") String secretoWebhook,
            @Value("${PMS_STRIPE_URL_EXITO:https://example.invalid/resultado#exito}") String urlExito,
            @Value("${PMS_STRIPE_URL_CANCELACION:https://example.invalid/resultado#cancelado}") String urlCancelacion,
            RestClient.Builder constructor, Clock reloj) {
        if (!clave.isBlank() && !clave.startsWith("sk_test_")) {
            throw new IllegalStateException("Stripe solo admite credenciales TEST");
        }
        this.clave = clave;
        this.secretoWebhook = secretoWebhook;
        this.urlExito = urlExito;
        this.urlCancelacion = urlCancelacion;
        this.http = constructor.baseUrl("https://api.stripe.com").build();
        this.reloj = reloj;
    }

    @Override
    public SesionCheckout crear(String idempotencia, BigDecimal importe,
            String moneda, String referenciaInterna) {
        if (clave.isBlank()) {
            String referencia = "cs_test_sim_" + UUID.nameUUIDFromBytes(
                    idempotencia.getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
            return new SesionCheckout(referencia,
                    "https://checkout.stripe.test/simulado/" + referencia);
        }
        var formulario = new LinkedMultiValueMap<String, String>();
        formulario.add("mode", "payment");
        formulario.add("success_url", urlExito);
        formulario.add("cancel_url", urlCancelacion);
        formulario.add("line_items[0][quantity]", "1");
        formulario.add("line_items[0][price_data][currency]", moneda.toLowerCase());
        formulario.add("line_items[0][price_data][unit_amount]",
                importe.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).toPlainString());
        formulario.add("line_items[0][price_data][product_data][name]", "Reserva hotelera");
        formulario.add("metadata[transaccion]", referenciaInterna);
        var respuesta = http.post().uri("/v1/checkout/sessions")
                .headers(h -> {
                    h.setBearerAuth(clave);
                    h.set("Idempotency-Key", idempotencia);
                })
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(formulario).retrieve().body(RespuestaStripe.class);
        if (respuesta == null || respuesta.id() == null || respuesta.url() == null) {
            throw new IllegalStateException("Stripe no devolvió una sesión Checkout válida");
        }
        return new SesionCheckout(respuesta.id(), respuesta.url());
    }

    @Override
    public SesionCheckout consultar(String referenciaCheckout) {
        if (clave.isBlank()) {
            return new SesionCheckout(referenciaCheckout,
                    "https://checkout.stripe.test/simulado/" + referenciaCheckout);
        }
        var respuesta = http.get().uri("/v1/checkout/sessions/{id}", referenciaCheckout)
                .headers(h -> h.setBearerAuth(clave))
                .retrieve().body(RespuestaStripe.class);
        if (respuesta == null || respuesta.url() == null) {
            throw new IllegalStateException("Stripe no devolvió la sesión Checkout");
        }
        return new SesionCheckout(respuesta.id(), respuesta.url());
    }

    @Override
    public void expirar(String referenciaCheckout) {
        if (clave.isBlank() || referenciaCheckout == null) {
            return;
        }
        http.post().uri("/v1/checkout/sessions/{id}/expire", referenciaCheckout)
                .headers(h -> h.setBearerAuth(clave)).retrieve().toBodilessEntity();
    }

    @Override
    public void reembolsar(String idempotencia, String referenciaPago,
            BigDecimal importe, String moneda) {
        if (clave.isBlank()) {
            return;
        }
        var formulario = new LinkedMultiValueMap<String, String>();
        formulario.add("payment_intent", referenciaPago);
        formulario.add("amount", importe.movePointRight(2).setScale(0).toPlainString());
        http.post().uri("/v1/refunds").headers(h -> {
            h.setBearerAuth(clave);
            h.set("Idempotency-Key", idempotencia);
        }).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(formulario).retrieve().toBodilessEntity();
    }

    @Override
    public void verificarFirma(String cuerpo, String firma) {
        if (secretoWebhook.isBlank()) {
            throw new CredencialPublicaException(
                    "La verificación webhook no está configurada");
        }
        long marca = -1;
        String recibida = null;
        try {
            if (firma != null) {
                for (String parte : firma.split(",")) {
                    String[] par = parte.split("=", 2);
                    if (par.length == 2 && "t".equals(par[0])) {
                        marca = Long.parseLong(par[1]);
                    } else if (par.length == 2 && "v1".equals(par[0])) {
                        recibida = par[1];
                    }
                }
            }
        } catch (NumberFormatException ex) {
            throw new CredencialPublicaException("Firma Stripe inválida");
        }
        if (marca < 0 || recibida == null
                || Duration.between(Instant.ofEpochSecond(marca), reloj.instant()).abs()
                        .compareTo(Duration.ofMinutes(5)) > 0) {
            throw new CredencialPublicaException("Firma Stripe inválida");
        }
        String esperada = hmac(marca + "." + cuerpo, secretoWebhook);
        if (!java.security.MessageDigest.isEqual(
                esperada.getBytes(StandardCharsets.US_ASCII),
                recibida.getBytes(StandardCharsets.US_ASCII))) {
            throw new CredencialPublicaException("Firma Stripe inválida");
        }
    }

    private static String hmac(String carga, String secreto) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(carga.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private record RespuestaStripe(String id, String url) {
    }
}
