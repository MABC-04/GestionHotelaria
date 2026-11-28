package com.hotel.pms.tablero;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Resumen operativo del día para la portada. */
@RestController
@RequestMapping("/api/tablero")
public class TableroController {

    private final TableroService servicio;

    public TableroController(TableroService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public TableroDto resumen(
            @RequestParam(name = "fecha", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {
        return servicio.resumen(fecha);
    }
}
