package com.hotel.pms.disponibilidad;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Habitación libre para un rango, con su desglose de precios.
 *
 * <p>Cuando falta algún {@code precio_noche} (RN-04), {@code sinPrecio} es
 * {@code true}, se listan las fechas afectadas y los importes son {@code null}:
 * la API no inventa una tarifa.</p>
 */
public record HabitacionDisponibleDto(
        UUID habitacionId,
        String numero,
        String tipoCodigo,
        String tipoNombre,
        String tarifaCodigo,
        Integer noches,
        List<PrecioNocheDto> preciosPorNoche,
        BigDecimal subtotal,
        BigDecimal impuestos,
        BigDecimal total,
        boolean sinPrecio,
        List<LocalDate> nochesSinPrecio,
        boolean estanciaValida,
        Integer estanciaMinima) {
}
