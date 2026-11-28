package com.hotel.pms.inventario;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Inventario y tarifas: solo lectura. */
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
}
