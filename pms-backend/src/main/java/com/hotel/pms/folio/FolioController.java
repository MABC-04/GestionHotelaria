package com.hotel.pms.folio;

import java.util.UUID;

import org.springframework.http.HttpStatus;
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
@RequestMapping("/api/folios")
public class FolioController {

    private final FolioService servicio;

    public FolioController(FolioService servicio) {
        this.servicio = servicio;
    }

    @PostMapping("/{id}/cargos")
    public ResponseEntity<MovimientoFolioDto> cargo(
            @PathVariable("id") UUID id,
            @Valid @RequestBody CargoRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        ResultadoMovimiento resultado = servicio.registrarCargo(id, solicitud, usuario);
        return ResponseEntity.status(resultado.creado() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(resultado.movimiento());
    }

    @PostMapping("/{id}/pagos")
    public ResponseEntity<MovimientoFolioDto> pago(
            @PathVariable("id") UUID id,
            @Valid @RequestBody PagoRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        ResultadoMovimiento resultado = servicio.registrarPago(id, solicitud, usuario);
        return ResponseEntity.status(resultado.creado() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(resultado.movimiento());
    }

    @GetMapping("/{id}/comprobante")
    public ComprobanteDto comprobante(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.comprobante(id, usuario);
    }
}
