package com.hotel.pms.huesped;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** Estancia previa de un huésped, visible al hacer check-in (HU-09). */
public record EstanciaAnteriorDto(
        String codigoConfirmacion, OffsetDateTime llegadaReal, OffsetDateTime salidaReal,
        String estado, String numeroHabitacion, BigDecimal total) {

    /** Compatibilidad temporal para consumidores que solo conocían fechas planificadas. */
    public EstanciaAnteriorDto(
            String codigoConfirmacion, LocalDate fechaEntrada, LocalDate fechaSalida,
            String estado, String numeroHabitacion, BigDecimal total) {
        this(codigoConfirmacion, fechaEntrada.atStartOfDay().atOffset(ZoneOffset.UTC),
                fechaSalida.atStartOfDay().atOffset(ZoneOffset.UTC),
                estado, numeroHabitacion, total);
    }
}
