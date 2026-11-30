package com.hotel.pms.administracion;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/** Roles, usuarios y catálogo de permisos (HU-26). */
@RestController
public class RolController {

    private final RolService servicio;

    public RolController(RolService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/api/roles")
    public List<RolDto> roles() {
        return servicio.roles();
    }

    @GetMapping("/api/usuarios")
    public List<UsuarioDto> usuarios() {
        return servicio.usuarios();
    }

    @PutMapping("/api/roles/{id}/permisos")
    public RolDto cambiarPermisos(
            @PathVariable("id") UUID id,
            @Valid @RequestBody CambiarPermisosRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.cambiarPermisos(id, solicitud, usuario);
    }
}
