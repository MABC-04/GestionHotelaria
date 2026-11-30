package com.hotel.pms.pago;

import static com.hotel.pms.publico.ContratoPublicoDto.Checkout;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/publico/pagos")
public class PagoPublicoController {
    private final PagoPublicoService servicio;

    public PagoPublicoController(PagoPublicoService servicio) {
        this.servicio = servicio;
    }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    public Checkout checkout(
            @RequestHeader("Authorization") String autorizacion,
            @RequestHeader("Idempotency-Key") String idempotencia) {
        return servicio.checkout(autorizacion, idempotencia);
    }

    @PostMapping("/webhooks/stripe")
    public PagoPublicoService.ResultadoWebhook webhook(
            @RequestHeader("Stripe-Signature") String firma,
            @RequestBody String cuerpo) {
        return servicio.webhook(cuerpo, firma);
    }
}
