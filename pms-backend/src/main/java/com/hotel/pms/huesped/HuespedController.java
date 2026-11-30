package com.hotel.pms.huesped;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import com.hotel.pms.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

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

    @PutMapping("/api/reservas/{id}/perfil")
    public HuespedPerfilDto actualizar(
            @PathVariable("id") UUID id,
            @Valid @RequestBody ActualizarPerfilHuespedRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.actualizar(id, solicitud, usuario);
    }
}
