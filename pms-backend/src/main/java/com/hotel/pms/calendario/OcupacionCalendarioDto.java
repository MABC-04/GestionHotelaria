package com.hotel.pms.calendario;

import java.time.LocalDate;
import java.util.UUID;

/** Reserva visible en el calendario, deliberadamente sin datos del huésped. */
public record OcupacionCalendarioDto(
        UUID reservaId,
        String codigoConfirmacion,
        String estado,
        LocalDate entrada,
        LocalDate salida) {
}
