package com.hotel.pms.noshow;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.seguridad.UsuarioAutenticado;

@RestController
@RequestMapping("/api/reservas")
public class NoShowController {
    private final NoShowService servicio;

    public NoShowController(NoShowService servicio) {
        this.servicio = servicio;
    }

    @PostMapping("/{id}/no-show")
    public NoShowService.ResultadoNoShow registrar(
            @PathVariable("id") UUID id,
            @RequestHeader("Idempotency-Key") String idempotencia,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.registrarManual(id, idempotencia, usuario);
    }
}
