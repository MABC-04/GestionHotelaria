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
 * Indicadores hoteleros por habitaciones-noche, recortados al intervalo
 * semiabierto solicitado. Los ingresos son solo alojamiento, netos de
 * descuento y sin impuestos; no incluyen cargos de folio ni cobros.
 */
@Service
public class ReporteService {

    private static final String BASE_NOCHES = """
            WITH noches AS (
                SELECT r.id AS reserva_id, r.canal_id, n.fecha,
                       CASE
                         WHEN e.id IS NOT NULL
                          AND n.fecha >= (e.llegada_real AT TIME ZONE p.zona_horaria)::date
                          AND n.fecha < COALESCE(
                                (e.salida_real AT TIME ZONE p.zona_horaria)::date,
                                LEAST(p.fecha_operativa + 1, rh.fecha_salida))
                           THEN 'REAL'
                         WHEN r.estado IN ('PENDIENTE','CONFIRMADA','EN_CASA')
                          AND n.fecha >= p.fecha_operativa
                           THEN 'PROYECCION'
                       END AS tipo,
                       COALESCE(pn.monto, 0)
                         * (1 - r.descuento_porcentaje / 100.0) AS ingreso
                  FROM reserva_habitacion rh
                  JOIN reserva r ON r.id = rh.reserva_id
                  JOIN propiedad p ON p.id = r.propiedad_id
                  LEFT JOIN estancia e ON e.reserva_id = r.id
                  CROSS JOIN LATERAL generate_series(
                        GREATEST(rh.fecha_entrada, CAST(:desde AS date)),
                        LEAST(rh.fecha_salida, CAST(:hasta AS date)) - 1,
                        interval '1 day') AS n(fecha)
                  LEFT JOIN precio_noche pn
                    ON pn.tarifa_id = rh.tarifa_id AND pn.fecha = n.fecha::date
                 WHERE rh.fecha_entrada < CAST(:hasta AS date)
                   AND rh.fecha_salida > CAST(:desde AS date)
                   AND r.estado IN ('PENDIENTE','CONFIRMADA','EN_CASA','FINALIZADA')
            ), clasificadas AS (
                SELECT reserva_id, canal_id, fecha::date AS fecha, tipo,
                       ingreso::numeric AS ingreso
                  FROM noches
                 WHERE tipo IS NOT NULL
            )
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

        long habitaciones = jdbc.sql("SELECT count(*) FROM habitacion WHERE NOT fuera_de_servicio")
                .query(Long.class).single();
        long disponibles = Math.multiplyExact(habitaciones, ChronoUnit.DAYS.between(inicio, fin));
        Totales totales = jdbc.sql(BASE_NOCHES + """
                SELECT count(*) FILTER (WHERE tipo = 'REAL') AS reales,
                       count(*) FILTER (WHERE tipo = 'PROYECCION') AS proyectadas,
                       COALESCE(sum(ingreso) FILTER (WHERE tipo = 'REAL'), 0) AS ingreso_real,
                       COALESCE(sum(ingreso) FILTER (WHERE tipo = 'PROYECCION'), 0) AS ingreso_proyectado
                  FROM clasificadas
                """)
                .param("desde", inicio).param("hasta", fin)
                .query((rs, fila) -> new Totales(
                        rs.getLong("reales"), rs.getLong("proyectadas"),
                        rs.getBigDecimal("ingreso_real"), rs.getBigDecimal("ingreso_proyectado")))
                .single();
        long nochesVendidas = totales.reales() + totales.proyectadas();
        BigDecimal ingresos = totales.ingresoReal().add(totales.ingresoProyectado())
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal ocupacion = disponibles == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(nochesVendidas * 100L)
                        .divide(BigDecimal.valueOf(disponibles), 1, RoundingMode.HALF_UP);
        BigDecimal adr = nochesVendidas == 0
                ? BigDecimal.ZERO
                : ingresos.divide(BigDecimal.valueOf(nochesVendidas), 2, RoundingMode.HALF_UP);
        BigDecimal revpar = disponibles == 0
                ? BigDecimal.ZERO
                : ingresos.divide(BigDecimal.valueOf(disponibles), 2, RoundingMode.HALF_UP);

        long cancelaciones = jdbc.sql("""
                SELECT count(*)
                  FROM reserva r JOIN propiedad p ON p.id = r.propiedad_id
                 WHERE r.fecha_cancelacion IS NOT NULL
                   AND (r.fecha_cancelacion AT TIME ZONE p.zona_horaria)::date >= :desde
                   AND (r.fecha_cancelacion AT TIME ZONE p.zona_horaria)::date < :hasta
                """)
                .param("desde", inicio).param("hasta", fin)
                .query(Long.class).single();
        String moneda = jdbc.sql("SELECT moneda FROM propiedad ORDER BY id LIMIT 1")
                .query(String.class).single().trim();

        List<OrigenDto> porCanal = jdbc.sql(BASE_NOCHES + """
                SELECT c.nombre AS canal, count(DISTINCT x.reserva_id) AS reservas,
                       count(*) FILTER (WHERE x.tipo = 'REAL') AS reales,
                       count(*) FILTER (WHERE x.tipo = 'PROYECCION') AS proyectadas,
                       COALESCE(sum(x.ingreso) FILTER (WHERE x.tipo = 'REAL'), 0) AS ingreso_real,
                       COALESCE(sum(x.ingreso) FILTER (WHERE x.tipo = 'PROYECCION'), 0) AS ingreso_proyectado
                  FROM clasificadas x JOIN canal c ON c.id = x.canal_id
                 GROUP BY c.id, c.nombre
                 ORDER BY c.nombre
                """)
                .param("desde", inicio).param("hasta", fin)
                .query((rs, fila) -> {
                    BigDecimal real = rs.getBigDecimal("ingreso_real");
                    BigDecimal proyectado = rs.getBigDecimal("ingreso_proyectado");
                    return new OrigenDto(rs.getString("canal"), rs.getLong("reservas"),
                            real.add(proyectado).setScale(2, RoundingMode.HALF_UP),
                            rs.getLong("reales"), rs.getLong("proyectadas"),
                            real.setScale(2, RoundingMode.HALF_UP),
                            proyectado.setScale(2, RoundingMode.HALF_UP));
                }).list();

        List<TendenciaDto> tendencias = jdbc.sql(BASE_NOCHES + """
                , dias AS (
                    SELECT generate_series(CAST(:desde AS date),
                                           CAST(:hasta AS date) - 1,
                                           interval '1 day')::date AS fecha
                )
                SELECT d.fecha,
                       count(*) FILTER (WHERE x.tipo = 'REAL') AS reales,
                       count(*) FILTER (WHERE x.tipo = 'PROYECCION') AS proyectadas,
                       COALESCE(sum(x.ingreso) FILTER (WHERE x.tipo = 'REAL'), 0) AS ingreso_real,
                       COALESCE(sum(x.ingreso) FILTER (WHERE x.tipo = 'PROYECCION'), 0) AS ingreso_proyectado
                  FROM dias d LEFT JOIN clasificadas x ON x.fecha = d.fecha
                 GROUP BY d.fecha ORDER BY d.fecha
                """)
                .param("desde", inicio).param("hasta", fin)
                .query((rs, fila) -> new TendenciaDto(
                        rs.getObject("fecha", LocalDate.class), habitaciones,
                        rs.getLong("reales"), rs.getLong("proyectadas"),
                        rs.getBigDecimal("ingreso_real").setScale(2, RoundingMode.HALF_UP),
                        rs.getBigDecimal("ingreso_proyectado").setScale(2, RoundingMode.HALF_UP)))
                .list();

        return new IndicadoresDto(inicio, fin, moneda, habitaciones, nochesVendidas, ocupacion,
                ingresos, adr, revpar, cancelaciones, porCanal, disponibles,
                totales.reales(), totales.proyectadas(),
                totales.ingresoReal().setScale(2, RoundingMode.HALF_UP),
                totales.ingresoProyectado().setScale(2, RoundingMode.HALF_UP),
                false, true, "ESTADO_ACTUAL", tendencias);
    }

    private record Totales(
            long reales, long proyectadas,
            BigDecimal ingresoReal, BigDecimal ingresoProyectado) {
    }
}
