package com.hotel.pms.huesped;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Estancia previa de un huésped, visible al hacer check-in (HU-09). */
public record EstanciaAnteriorDto(
        String codigoConfirmacion, LocalDate fechaEntrada, LocalDate fechaSalida,
        String estado, String numeroHabitacion, BigDecimal total) {
}
