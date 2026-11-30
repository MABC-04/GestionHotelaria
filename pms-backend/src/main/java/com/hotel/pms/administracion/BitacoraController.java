package com.hotel.pms.administracion;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Consulta de auditoría (HU-27). */
@RestController
public class BitacoraController {

    private final BitacoraService servicio;

    public BitacoraController(BitacoraService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/api/bitacora")
    public PaginaBitacoraDto listar(
            @RequestParam(name = "entidad", required = false) String entidad,
            @RequestParam(name = "entidadId", required = false) UUID entidadId,
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(name = "actor", required = false) String actor,
            @RequestParam(name = "accion", required = false) String accion,
            @RequestParam(name = "pagina", defaultValue = "0") int pagina,
            @RequestParam(name = "tamano", defaultValue = "100") int tamano) {
        return servicio.listar(entidad, entidadId, desde, hasta, actor, accion, pagina, tamano);
    }
}
