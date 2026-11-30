package com.hotel.pms.reserva;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.seguridad.UsuarioAutenticado;
import com.hotel.pms.estancia.CheckInRequest;
import com.hotel.pms.estancia.EstanciaDto;
import com.hotel.pms.estancia.EstanciaService;

import jakarta.validation.Valid;

/** API de reservas: el M1 pasa a poder ejercitarse por HTTP. */
@RestController
@RequestMapping("/api/reservas")
public class ReservaController {

    private final ReservaService servicio;
    private final EstanciaService estancias;

    @Autowired
    public ReservaController(ReservaService servicio, EstanciaService estancias) {
        this.servicio = servicio;
        this.estancias = estancias;
    }

    /** Compatibilidad con consumidores que construyen el controlador manualmente. */
    public ReservaController(ReservaService servicio) {
        this(servicio, null);
    }

    @PostMapping
    public ResponseEntity<ReservaDetalleDto> crear(
            @Valid @RequestBody CrearReservaRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        UUID id = servicio.crear(solicitud, usuario);
        return ResponseEntity.status(HttpStatus.CREATED).body(servicio.obtener(id, usuario));
    }

    @GetMapping
    public List<ReservaResumenDto> listar(
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(name = "estado", required = false) String estado) {
        return servicio.listar(desde, hasta, estado);
    }

    @GetMapping("/{id}")
    public ReservaDetalleDto obtener(@PathVariable("id") UUID id,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.obtener(id, usuario);
    }

    @PatchMapping("/{id}")
    public ReservaDetalleDto modificar(
            @PathVariable("id") UUID id,
            @Valid @RequestBody ModificarReservaRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.modificar(id, solicitud, usuario);
    }

    @PostMapping("/{id}/cancelar")
    public CancelacionRespuestaDto cancelar(
            @PathVariable("id") UUID id,
            @Valid @RequestBody CancelarReservaRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.cancelar(id, solicitud, usuario);
    }

    @PostMapping("/{id}/confirmar")
    public ReservaDetalleDto confirmar(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.confirmar(id, usuario);
    }

    @PostMapping("/{id}/check-in")
    public ResponseEntity<EstanciaDto> checkIn(
            @PathVariable("id") UUID id,
            @Valid @RequestBody(required = false) CheckInRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        EstanciaDto estancia = estancias.checkIn(id,
                solicitud == null ? new CheckInRequest(null, null) : solicitud, usuario);
        return ResponseEntity.status(HttpStatus.CREATED).body(estancia);
    }
}
