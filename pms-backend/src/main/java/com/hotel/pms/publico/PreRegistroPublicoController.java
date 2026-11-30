package com.hotel.pms.publico;

import static com.hotel.pms.publico.ContratoPublicoDto.*;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/publico/pre-registros")
public class PreRegistroPublicoController {
    private final PreRegistroPublicoService servicio;

    public PreRegistroPublicoController(PreRegistroPublicoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public PreRegistro consultar(@RequestHeader("Authorization") String autorizacion) {
        return servicio.consultar(autorizacion);
    }

    @PutMapping
    public PreRegistro completar(
            @RequestHeader("Authorization") String autorizacion,
            @RequestHeader("Idempotency-Key") String idempotencia,
            @Valid @RequestBody CompletarPreRegistro solicitud) {
        return servicio.completar(autorizacion, idempotencia, solicitud);
    }
}
