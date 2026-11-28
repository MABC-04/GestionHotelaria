package com.hotel.pms.propiedad;

import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.comun.RecursoNoEncontradoException;

/**
 * Configuración de la propiedad: primer endpoint de la capa de aplicación.
 *
 * <p>Se consulta con {@link JdbcClient} y SQL explícito, sin entidades JPA
 * (decisión confirmada antes de la Fase 0).</p>
 */
@RestController
@RequestMapping("/api/propiedad")
public class PropiedadController {

    private static final String CONSULTA = """
            SELECT nombre, moneda, zona_horaria, hora_check_in, hora_check_out,
                   hora_limite_sin_garantia, fecha_operativa
              FROM propiedad
            """;

    private final JdbcClient jdbc;

    public PropiedadController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public PropiedadDto obtener() {
        return jdbc.sql(CONSULTA)
                .query((rs, fila) -> new PropiedadDto(
                        rs.getString("nombre"),
                        rs.getString("moneda"),
                        rs.getString("zona_horaria"),
                        rs.getObject("hora_check_in", LocalTime.class),
                        rs.getObject("hora_check_out", LocalTime.class),
                        rs.getObject("hora_limite_sin_garantia", LocalTime.class),
                        rs.getObject("fecha_operativa", LocalDate.class)))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "No hay una propiedad configurada en el sistema"));
    }
}
