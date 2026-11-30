package com.hotel.pms.huesped;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Perfil del huésped de una reserva (HU-09). */
@RestController
public class HuespedController {

    private final HuespedService servicio;

    public HuespedController(HuespedService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/api/reservas/{id}/perfil")
    public HuespedPerfilDto perfil(@PathVariable("id") UUID id) {
        return servicio.perfil(id);
    }
}
