package com.hotel.pms.disponibilidad;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.hotel.pms.comun.RangoInvalidoException;
import com.hotel.pms.inventario.HabitacionDto;
import com.hotel.pms.inventario.InventarioService;

/**
 * Disponibilidad y cotización de solo lectura.
 *
 * <p>La habitación está libre si no tiene ninguna línea activa cuyo rango
 * {@code [)} se solape con el solicitado y no está fuera de servicio. La
 * tarifa vigente se elige por código (decisión de la Fase A) y cada noche se
 * cotiza con su {@code precio_noche}; si falta uno, se declara {@code sinPrecio}
 * sin inventar importes (RN-04).</p>
 */
@Service
public class DisponibilidadService {

    private static final BigDecimal CIEN = new BigDecimal("100");

    private static final String SQL_TARIFA = """
            SELECT t.id, t.codigo, t.estancia_minima
              FROM tarifa t
             WHERE t.tipo_habitacion_id = :tipoId
               AND t.activa
               AND t.vigencia_inicio <= :desde
                AND t.vigencia_fin >= :fin
                AND (:hasta - :desde) >= t.estancia_minima
                AND (t.estancia_maxima = 0 OR (:hasta - :desde) <= t.estancia_maxima)
                AND (:desde - (SELECT fecha_operativa FROM propiedad LIMIT 1))
                    >= t.cierre_llegada_dias
                AND (:hasta - (SELECT fecha_operativa FROM propiedad LIMIT 1))
                    >= t.cierre_salida_dias
             ORDER BY t.codigo
             LIMIT 1
            """;

    private static final String SQL_SOLAPADA = """
            SELECT EXISTS (
                SELECT 1 FROM reserva_habitacion rh
                 WHERE rh.habitacion_id = :habitacionId
                   AND rh.estado_activo
                   AND daterange(rh.fecha_entrada, rh.fecha_salida, '[)')
                       && daterange(CAST(:desde AS date), CAST(:hasta AS date), '[)')
                UNION ALL
                SELECT 1 FROM retencion_inventario ri
                 WHERE ri.habitacion_id = :habitacionId
                   AND ri.estado = 'ACTIVA'
                   AND ri.expira_en > CURRENT_TIMESTAMP
                   AND daterange(ri.fecha_entrada, ri.fecha_salida, '[)')
                       && daterange(CAST(:desde AS date), CAST(:hasta AS date), '[)')
            )
            """;

    private static final String SQL_PRECIO = """
            SELECT monto, impuesto_porcentaje
              FROM precio_noche
             WHERE tarifa_id = :tarifaId AND fecha = :fecha
            """;

    private static final String SQL_MONEDA = "SELECT moneda FROM propiedad LIMIT 1";

    private final JdbcClient jdbc;
    private final InventarioService inventario;

    public DisponibilidadService(JdbcClient jdbc, InventarioService inventario) {
        this.jdbc = jdbc;
        this.inventario = inventario;
    }

    public DisponibilidadDto consultar(LocalDate desde, LocalDate hasta, String tipo) {
        if (desde == null || hasta == null) {
            throw new RangoInvalidoException("Debe indicar las fechas desde y hasta");
        }
        if (!desde.isBefore(hasta)) {
            throw new RangoInvalidoException("La fecha de entrada debe ser anterior a la de salida");
        }

        List<LocalDate> noches = new ArrayList<>();
        for (LocalDate fecha = desde; fecha.isBefore(hasta); fecha = fecha.plusDays(1)) {
            noches.add(fecha);
        }
        LocalDate fin = hasta.minusDays(1);

        List<HabitacionDisponibleDto> libres = new ArrayList<>();
        for (HabitacionDto habitacion : inventario.habitaciones(tipo)) {
            if (habitacion.fueraDeServicio() || solapada(habitacion.id(), desde, hasta)) {
                continue;
            }
            libres.add(cotizar(habitacion, desde, fin, noches));
        }

        String moneda = jdbc.sql(SQL_MONEDA)
                .query((rs, fila) -> rs.getString(1))
                .stream()
                .findFirst()
                .orElse("USD");
        return new DisponibilidadDto(desde, hasta, noches.size(), moneda, libres);
    }

    private boolean solapada(UUID habitacionId, LocalDate desde, LocalDate hasta) {
        return jdbc.sql(SQL_SOLAPADA)
                .param("habitacionId", habitacionId)
                .param("desde", desde)
                .param("hasta", hasta)
                .query((rs, fila) -> rs.getBoolean(1))
                .single();
    }

    private HabitacionDisponibleDto cotizar(
            HabitacionDto habitacion, LocalDate desde, LocalDate fin, List<LocalDate> noches) {
        Optional<TarifaCotizacion> tarifa = jdbc.sql(SQL_TARIFA)
                .param("tipoId", habitacion.tipoId())
                .param("desde", desde)
                .param("fin", fin)
                .param("hasta", noches.get(noches.size() - 1).plusDays(1))
                .query((rs, fila) -> new TarifaCotizacion(
                        rs.getObject("id", UUID.class),
                        rs.getString("codigo"),
                        rs.getInt("estancia_minima")))
                .optional();

        if (tarifa.isEmpty()) {
            return new HabitacionDisponibleDto(
                    habitacion.id(), habitacion.numero(), habitacion.tipoCodigo(), habitacion.tipoNombre(),
                    null, noches.size(), List.of(), null, null, null,
                    true, noches, true, null);
        }

        TarifaCotizacion elegida = tarifa.get();
        List<PrecioNocheDto> precios = new ArrayList<>();
        List<LocalDate> nochesSinPrecio = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal impuestos = BigDecimal.ZERO;

        for (LocalDate noche : noches) {
            Optional<Precio> precio = jdbc.sql(SQL_PRECIO)
                    .param("tarifaId", elegida.id())
                    .param("fecha", noche)
                    .query((rs, fila) -> new Precio(
                            rs.getBigDecimal("monto"), rs.getBigDecimal("impuesto_porcentaje")))
                    .optional();
            if (precio.isEmpty()) {
                nochesSinPrecio.add(noche);
                continue;
            }
            BigDecimal impuesto = precio.get().monto()
                    .multiply(precio.get().porcentaje())
                    .divide(CIEN, 2, RoundingMode.HALF_UP);
            precios.add(new PrecioNocheDto(noche, precio.get().monto(), precio.get().porcentaje(), impuesto));
            subtotal = subtotal.add(precio.get().monto());
            impuestos = impuestos.add(impuesto);
        }

        boolean sinPrecio = !nochesSinPrecio.isEmpty();
        return new HabitacionDisponibleDto(
                habitacion.id(), habitacion.numero(), habitacion.tipoCodigo(), habitacion.tipoNombre(),
                elegida.codigo(), noches.size(), precios,
                sinPrecio ? null : subtotal,
                sinPrecio ? null : impuestos,
                sinPrecio ? null : subtotal.add(impuestos),
                sinPrecio, nochesSinPrecio,
                noches.size() >= elegida.estanciaMinima(), elegida.estanciaMinima());
    }

    private record TarifaCotizacion(UUID id, String codigo, Integer estanciaMinima) {
    }

    private record Precio(BigDecimal monto, BigDecimal porcentaje) {
    }
}
