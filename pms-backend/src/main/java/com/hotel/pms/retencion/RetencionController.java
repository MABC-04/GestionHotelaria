package com.hotel.pms.retencion;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/retenciones")
public class RetencionController {

    private final RetencionService servicio;

    public RetencionController(RetencionService servicio) {
        this.servicio = servicio;
    }

    @PostMapping
    public ResponseEntity<RetencionDto> crear(
            @Valid @RequestBody CrearRetencionRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        ResultadoCrearRetencion resultado = servicio.crear(solicitud, usuario);
        if (!resultado.nueva()) {
            return ResponseEntity.ok(resultado.retencion());
        }
        return ResponseEntity.created(
                URI.create("/api/retenciones/" + resultado.retencion().id()))
                .body(resultado.retencion());
    }

    @GetMapping("/{id}")
    public RetencionDto obtener(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.obtener(id, usuario);
    }

    @PostMapping("/{id}/liberar")
    public RetencionDto liberar(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.liberar(id, usuario);
    }
}
