package com.hotel.pms.administracion;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {

    private final UsuarioService servicio;

    public UsuarioController(UsuarioService servicio) {
        this.servicio = servicio;
    }

    @PostMapping
    public ResponseEntity<UsuarioDto> crear(
            @Valid @RequestBody CrearUsuarioRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado actor) {
        UsuarioDto creado = servicio.crear(solicitud, actor);
        return ResponseEntity.created(URI.create("/api/usuarios/" + creado.id())).body(creado);
    }

    @PatchMapping("/{id}")
    public UsuarioDto actualizar(
            @PathVariable("id") UUID id,
            @Valid @RequestBody ActualizarUsuarioRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.actualizar(id, solicitud, actor);
    }

    @PutMapping("/{id}/rol")
    public UsuarioDto asignarRol(
            @PathVariable("id") UUID id,
            @Valid @RequestBody AsignarRolRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.asignarRol(id, solicitud, actor);
    }

    @PatchMapping("/{id}/estado")
    public UsuarioDto cambiarEstado(
            @PathVariable("id") UUID id,
            @Valid @RequestBody CambiarEstadoUsuarioRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.cambiarEstado(id, solicitud, actor);
    }
}
