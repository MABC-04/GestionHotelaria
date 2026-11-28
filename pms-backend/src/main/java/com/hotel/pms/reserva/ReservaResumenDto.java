package com.hotel.pms.reserva;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Fila de la lista de reservas. */
public record ReservaResumenDto(
        UUID id,
        String codigoConfirmacion,
        LocalDate fechaEntrada,
        LocalDate fechaSalida,
        String estado,
        String titular,
        String habitacion,
        BigDecimal total) {
}
