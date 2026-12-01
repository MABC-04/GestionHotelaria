package com.hotel.pms.publico;

import static com.hotel.pms.publico.ContratoPublicoDto.*;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import com.hotel.pms.comun.ReglaNegocioException;

@RestController
@Validated
@RequestMapping("/api/publico")
public class ReservaPublicaController {
    private final ReservaPublicaService servicio;

    public ReservaPublicaController(ReservaPublicaService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/disponibilidad")
    public Disponibilidad disponibilidad(
            @RequestParam("fechaEntrada") LocalDate fechaEntrada,
            @RequestParam("fechaSalida") LocalDate fechaSalida,
            @RequestParam("adultos") @Min(1) @Max(20) int adultos,
            @RequestParam(name = "ninos", defaultValue = "0") @Min(0) @Max(20) int ninos,
            @RequestParam(name = "tipo", required = false) String tipo) {
        return servicio.disponibilidad(
                new SolicitudBusqueda(fechaEntrada, fechaSalida, adultos, ninos, tipo));
    }

    @PostMapping("/sesiones")
    public ResponseEntity<SesionCreada> crearSesion(
            @Valid @RequestBody SolicitudBusqueda solicitud) {
        return ResponseEntity.status(HttpStatus.CREATED).body(servicio.crearSesion(solicitud));
    }

    @PostMapping("/retenciones")
    public RetencionActual retener(
            @RequestHeader("Authorization") String autorizacion,
            @RequestHeader("Idempotency-Key") String idempotencia) {
        exigirIdempotencia(idempotencia);
        return servicio.retencionActual(autorizacion, "RETENCION:LEER");
    }

    @GetMapping("/retenciones/actual")
    public RetencionActual retencion(
            @RequestHeader("Authorization") String autorizacion) {
        return servicio.retencionActual(autorizacion, "RETENCION:LEER");
    }

    @DeleteMapping("/retenciones/actual")
    public RetencionActual liberar(
            @RequestHeader("Authorization") String autorizacion,
            @RequestHeader("Idempotency-Key") String idempotencia) {
        exigirIdempotencia(idempotencia);
        return servicio.liberar(autorizacion);
    }

    /**
     * Primera ejecución: 201 y credenciales de una sola entrega. Repetición con
     * igual clave/payload: 409 RESULTADO_IDEMPOTENTE_NO_REVELABLE, sin crear
     * reserva ni credenciales adicionales. Igual clave con otro payload: 409
     * CONFLICTO_OPERACION.
     */
    @PostMapping("/reservas")
    public ResponseEntity<ReservaCreada> crearReserva(
            @RequestHeader("Authorization") String autorizacion,
            @RequestHeader("Idempotency-Key") String idempotencia,
            @Valid @RequestBody CrearReserva solicitud) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(servicio.crearReserva(autorizacion, idempotencia, solicitud));
    }

    @GetMapping("/reservas/estado")
    public EstadoReserva estado(
            @RequestHeader("Authorization") String autorizacion) {
        return servicio.estadoReserva(autorizacion);
    }

    private static void exigirIdempotencia(String clave) {
        if (clave == null || clave.isBlank() || clave.length() > 160) {
            throw new ReglaNegocioException("Idempotency-Key es obligatorio");
        }
    }
}
