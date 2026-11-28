package com.hotel.pms.disponibilidad;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Precio de una noche, con el impuesto ya desglosado. */
public record PrecioNocheDto(
        LocalDate fecha,
        BigDecimal monto,
        BigDecimal impuestoPorcentaje,
        BigDecimal impuesto) {
}
