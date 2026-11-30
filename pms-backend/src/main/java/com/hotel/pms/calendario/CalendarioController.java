package com.hotel.pms.calendario;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.seguridad.UsuarioAutenticado;

/** Consulta de calendario; no ofrece operaciones de escritura. */
@RestController
@RequestMapping("/api/calendario")
public class CalendarioController {

    private final CalendarioService servicio;

    public CalendarioController(CalendarioService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public CalendarioDto consultar(
            @RequestParam(name = "desde", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(name = "dias", defaultValue = "7") int dias,
            @RequestParam(name = "tipo", required = false) String tipo,
            @RequestParam(name = "piso", required = false) Integer piso,
            @RequestParam(name = "habitacion", required = false) String habitacion,
            @RequestParam(name = "estado", required = false) String estado,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        if (piso == null) {
            return servicio.consultar(desde, dias, tipo, habitacion, estado, usuario);
        }
        return servicio.consultar(desde, dias, tipo, piso, habitacion, estado, usuario);
    }
}
