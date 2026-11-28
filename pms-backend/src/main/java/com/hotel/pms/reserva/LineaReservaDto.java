package com.hotel.pms.reserva;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Línea de reserva por habitación y tarifa. */
public record LineaReservaDto(
        UUID habitacionId,
        String numero,
        String tarifaCodigo,
        LocalDate fechaEntrada,
        LocalDate fechaSalida,
        Integer noches,
        BigDecimal precioTotal) {
}
