package com.hotel.pms.estancia;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.folio.ComprobanteDto;
import com.hotel.pms.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/estancias")
public class EstanciaController {

    private final EstanciaService servicio;

    public EstanciaController(EstanciaService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public List<EstanciaDto> listar(@AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.listar(usuario);
    }

    @GetMapping("/{id}")
    public EstanciaDto obtener(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.obtener(id, usuario);
    }

    @GetMapping("/{id}/folio")
    public ComprobanteDto folio(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.folio(id, usuario);
    }

    @PostMapping("/{id}/check-out")
    public EstanciaDto checkOut(
            @PathVariable("id") UUID id,
            @Valid @RequestBody(required = false) CheckOutRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.checkOut(id,
                solicitud == null ? new CheckOutRequest(null, null) : solicitud, usuario);
    }
}
