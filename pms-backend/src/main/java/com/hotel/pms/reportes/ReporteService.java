package com.hotel.pms.reportes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.RangoInvalidoException;
import com.hotel.pms.tablero.TableroService;

/**
 * Indicadores base del negocio (HU-30).
 *
 * <p>Ingresos = suma de `reserva.total` de las reservas con entrada en el
 * periodo y estado comercial (no canceladas, no-show ni expiradas). ADR es el
 * ingreso por noche vendida y RevPAR el ingreso por habitación disponible.
 * Se usa el total de la reserva, no los pagos cobrados, para que el indicador
 * no dependa de que el folio esté liquidado.</p>
 */
@Service
public class ReporteService {

    private static final String SQL_INGRESOS = """
            SELECT COALESCE(SUM(total), 0) AS ingresos, count(*) AS reservas
              FROM reserva
             WHERE fecha_entrada >= :desde AND fecha_entrada < :hasta
               AND estado IN ('PENDIENTE','CONFIRMADA','EN_CASA','FINALIZADA')
            """;

    private static final String SQL_NOCHES = """
            SELECT COALESCE(SUM(rh.noches), 0)
              FROM reserva_habitacion rh
              JOIN reserva r ON r.id = rh.reserva_id
             WHERE r.fecha_entrada >= :desde AND r.fecha_entrada < :hasta
               AND r.estado IN ('PENDIENTE','CONFIRMADA','EN_CASA','FINALIZADA')
            """;

    private static final String SQL_CANCELACIONES = """
            SELECT count(*) FROM reserva
             WHERE fecha_entrada >= :desde AND fecha_entrada < :hasta
               AND estado = 'CANCELADA'
            """;

    private static final String SQL_CANALES = """
            SELECT c.nombre AS canal, count(*) AS reservas, COALESCE(SUM(r.total), 0) AS ingresos
              FROM reserva r
              JOIN canal c ON c.id = r.canal_id
             WHERE r.fecha_entrada >= :desde AND r.fecha_entrada < :hasta
               AND r.estado IN ('PENDIENTE','CONFIRMADA','EN_CASA','FINALIZADA')
             GROUP BY c.nombre
             ORDER BY c.nombre
            """;

    private final JdbcClient jdbc;

    public ReporteService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public IndicadoresDto indicadores(LocalDate desde, LocalDate hasta) {
        LocalDate inicio = desde == null ? LocalDate.now(TableroService.ZONA).withDayOfMonth(1) : desde;
        LocalDate fin = hasta == null ? inicio.plusMonths(1) : hasta;
        if (!inicio.isBefore(fin)) {
            throw new RangoInvalidoException("La fecha de inicio debe ser anterior a la de fin");
        }

        long habitaciones = jdbc.sql("SELECT count(*) FROM habitacion")
                .query((rs, fila) -> rs.getLong(1))
                .single();
        var ingresos = jdbc.sql(SQL_INGRESOS)
                .param("desde", inicio).param("hasta", fin)
                .query((rs, fila) -> new Ingresos(rs.getBigDecimal("ingresos"), rs.getLong("reservas")))
                .single();
        long noches = jdbc.sql(SQL_NOCHES)
                .param("desde", inicio).param("hasta", fin)
                .query((rs, fila) -> rs.getLong(1))
                .single();
        long cancelaciones = jdbc.sql(SQL_CANCELACIONES)
                .param("desde", inicio).param("hasta", fin)
                .query((rs, fila) -> rs.getLong(1))
                .single();
        String moneda = jdbc.sql("SELECT moneda FROM propiedad LIMIT 1")
                .query((rs, fila) -> rs.getString(1).trim())
                .single();

        List<OrigenDto> porCanal = jdbc.sql(SQL_CANALES)
                .param("desde", inicio).param("hasta", fin)
                .query((rs, fila) -> new OrigenDto(
                        rs.getString("canal"), rs.getLong("reservas"), rs.getBigDecimal("ingresos")))
                .list();

        BigDecimal dias = BigDecimal.valueOf(ChronoUnit.DAYS.between(inicio, fin));
        BigDecimal ocupacion = habitaciones == 0 || noches == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(noches).multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(habitaciones).multiply(dias), 1, RoundingMode.HALF_UP);
        BigDecimal adr = noches == 0
                ? BigDecimal.ZERO
                : ingresos.total().divide(BigDecimal.valueOf(noches), 2, RoundingMode.HALF_UP);
        BigDecimal revpar = habitaciones == 0
                ? BigDecimal.ZERO
                : ingresos.total().divide(BigDecimal.valueOf(habitaciones), 2, RoundingMode.HALF_UP);

        return new IndicadoresDto(inicio, fin, moneda, habitaciones, noches, ocupacion,
                ingresos.total(), adr, revpar, cancelaciones, porCanal);
    }

    private record Ingresos(BigDecimal total, long reservas) {
    }
}
