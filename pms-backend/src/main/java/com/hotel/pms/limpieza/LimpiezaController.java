package com.hotel.pms.limpieza;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api")
public class LimpiezaController {

    private final LimpiezaService servicio;

    public LimpiezaController(LimpiezaService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/limpieza")
    public List<TareaLimpiezaDto> listar(@AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.listar(usuario);
    }

    @PatchMapping("/habitaciones/{id}/estado-limpieza")
    public TareaLimpiezaDto cambiarEstado(
            @PathVariable("id") UUID id,
            @Valid @RequestBody CambiarEstadoLimpiezaRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.cambiarEstado(id, solicitud, usuario);
    }
}
