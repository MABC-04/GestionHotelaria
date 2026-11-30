package com.hotel.pms.inventario;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/** Inventario de lectura y administración autorizada de tarifas. */
@RestController
@RequestMapping("/api")
public class InventarioController {

    private final InventarioService servicio;

    public InventarioController(InventarioService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/habitaciones")
    public List<HabitacionDto> habitaciones(@RequestParam(name = "tipo", required = false) String tipo) {
        return servicio.habitaciones(tipo);
    }

    @GetMapping("/tarifas")
    public List<TarifaDto> tarifas(
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return servicio.tarifas(desde, hasta);
    }

    @GetMapping("/tarifas/{id}")
    public TarifaDto tarifa(@PathVariable("id") UUID id) {
        return servicio.tarifa(id);
    }

    @PostMapping("/tarifas")
    @ResponseStatus(HttpStatus.CREATED)
    public TarifaDto crearTarifa(@Valid @RequestBody GuardarTarifaRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.crear(solicitud, usuario);
    }

    @PatchMapping("/tarifas/{id}")
    public TarifaDto modificarTarifa(@PathVariable("id") UUID id,
            @Valid @RequestBody GuardarTarifaRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.modificar(id, solicitud, usuario);
    }

    @PatchMapping("/tarifas/{id}/estado")
    public TarifaDto cambiarEstadoTarifa(@PathVariable("id") UUID id,
            @Valid @RequestBody CambiarEstadoTarifaRequest solicitud,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return servicio.cambiarEstado(id, solicitud, usuario);
    }
}
