package com.hotel.pms.tablero;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Resumen operativo del día: ocupación, limpieza, llegadas y salidas. */
@Service
public class TableroService {

    /** Zona horaria de la propiedad, según la convención de la Fase 0. */
    public static final ZoneId ZONA = ZoneId.of("America/Guayaquil");

    private static final String SQL_LIMPIEZA = """
            SELECT estado_limpieza, count(*) AS total
              FROM habitacion
             GROUP BY estado_limpieza
             ORDER BY estado_limpieza
            """;

    private static final String SQL_OCUPADAS = """
            SELECT count(DISTINCT rh.habitacion_id)
              FROM reserva_habitacion rh
             WHERE rh.estado_activo
               AND rh.habitacion_id IS NOT NULL
               AND daterange(rh.fecha_entrada, rh.fecha_salida, '[)') @> CAST(:fecha AS date)
            """;

    private static final String SQL_MOVIMIENTOS = """
            SELECT r.codigo_confirmacion, h.nombre AS huesped,
                   coalesce(string_agg(DISTINCT hab.numero, ', '), '') AS habitaciones,
                   r.estado
              FROM reserva r
              JOIN huesped h ON h.id = r.titular_id
              LEFT JOIN reserva_habitacion rh ON rh.reserva_id = r.id AND rh.habitacion_id IS NOT NULL
              LEFT JOIN habitacion hab ON hab.id = rh.habitacion_id
             WHERE r.estado IN ('PENDIENTE', 'CONFIRMADA', 'EN_CASA')
               AND r.%s = :fecha
             GROUP BY r.id, r.codigo_confirmacion, h.nombre, r.estado
             ORDER BY r.codigo_confirmacion
            """;

    private final JdbcClient jdbc;

    public TableroService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public TableroDto resumen(LocalDate fecha) {
        LocalDate dia = fecha == null ? LocalDate.now(ZONA) : fecha;

        long totales = jdbc.sql("SELECT count(*) FROM habitacion")
                .query((rs, fila) -> rs.getLong(1))
                .single();

        Map<String, Long> porEstadoLimpieza = new LinkedHashMap<>();
        jdbc.sql(SQL_LIMPIEZA)
                .query((rs, fila) -> Map.entry(rs.getString(1), rs.getLong(2)))
                .list()
                .forEach(entrada -> porEstadoLimpieza.put(entrada.getKey(), entrada.getValue()));

        long ocupadas = jdbc.sql(SQL_OCUPADAS)
                .param("fecha", dia)
                .query((rs, fila) -> rs.getLong(1))
                .single();

        BigDecimal porcentaje = totales == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(ocupadas)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(totales), 1, RoundingMode.HALF_UP);

        return new TableroDto(
                dia, totales, ocupadas, totales - ocupadas, porcentaje, porEstadoLimpieza,
                movimientos("fecha_entrada", dia), movimientos("fecha_salida", dia));
    }

    private List<MovimientoDto> movimientos(String columna, LocalDate fecha) {
        String sql = SQL_MOVIMIENTOS.formatted(columna);
        return jdbc.sql(sql)
                .param("fecha", fecha)
                .query((rs, fila) -> new MovimientoDto(
                        rs.getString("codigo_confirmacion"),
                        rs.getString("huesped"),
                        rs.getString("habitaciones"),
                        rs.getString("estado")))
                .list();
    }
}
