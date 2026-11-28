package com.hotel.pms.inventario;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.hotel.pms.comun.RangoInvalidoException;

/** Consultas de solo lectura sobre habitaciones y tarifas. */
@Service
public class InventarioService {

    private static final String SQL_HABITACIONES = """
            SELECT h.id, h.tipo_habitacion_id, h.numero, h.piso,
                   t.codigo AS tipo_codigo, t.nombre AS tipo_nombre,
                   h.estado_limpieza, h.fuera_de_servicio
              FROM habitacion h
              JOIN tipo_habitacion t ON t.id = h.tipo_habitacion_id
             WHERE (CAST(:tipo AS text) IS NULL OR upper(t.codigo) = upper(CAST(:tipo AS text)))
             ORDER BY h.numero
            """;

    private static final String SQL_TARIFAS = """
            SELECT t.id, t.codigo, t.nombre, th.codigo AS tipo_codigo, t.plan,
                   p.codigo AS politica_codigo, p.horas_limite, p.cargo_noches,
                   p.cargo_porcentaje, p.reembolsable, t.estancia_minima,
                   t.estancia_maxima, t.cierre_llegada_dias,
                   t.vigencia_inicio, t.vigencia_fin
              FROM tarifa t
              JOIN tipo_habitacion th ON th.id = t.tipo_habitacion_id
              JOIN politica_cancelacion p ON p.id = t.politica_cancelacion_id
             WHERE (CAST(:desde AS date) IS NULL OR t.vigencia_fin >= CAST(:desde AS date))
               AND (CAST(:hasta AS date) IS NULL OR t.vigencia_inicio <= CAST(:hasta AS date))
             ORDER BY t.codigo
            """;

    private final JdbcClient jdbc;

    public InventarioService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<HabitacionDto> habitaciones(String tipo) {
        return jdbc.sql(SQL_HABITACIONES)
                .param("tipo", tipo)
                .query((rs, fila) -> new HabitacionDto(
                        rs.getObject("id", UUID.class),
                        rs.getObject("tipo_habitacion_id", UUID.class),
                        rs.getString("numero"),
                        rs.getInt("piso"),
                        rs.getString("tipo_codigo"),
                        rs.getString("tipo_nombre"),
                        rs.getString("estado_limpieza"),
                        rs.getBoolean("fuera_de_servicio")))
                .list();
    }

    public List<TarifaDto> tarifas(LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null && !desde.isBefore(hasta)) {
            throw new RangoInvalidoException("La fecha de inicio debe ser anterior a la de fin");
        }
        return jdbc.sql(SQL_TARIFAS)
                .param("desde", desde)
                .param("hasta", hasta)
                .query((rs, fila) -> new TarifaDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("codigo"),
                        rs.getString("nombre"),
                        rs.getString("tipo_codigo"),
                        rs.getString("plan"),
                        rs.getString("politica_codigo"),
                        rs.getInt("horas_limite"),
                        rs.getInt("cargo_noches"),
                        rs.getBigDecimal("cargo_porcentaje"),
                        rs.getBoolean("reembolsable"),
                        rs.getInt("estancia_minima"),
                        rs.getInt("estancia_maxima"),
                        rs.getInt("cierre_llegada_dias"),
                        rs.getObject("vigencia_inicio", LocalDate.class),
                        rs.getObject("vigencia_fin", LocalDate.class)))
                .list();
    }
}
