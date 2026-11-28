package com.hotel.pms.reserva;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/** Cambio de fechas o de habitación; vuelve a pasar por la restricción RN-01. */
public record ModificarReservaRequest(
        @NotNull LocalDate fechaEntrada,
        @NotNull LocalDate fechaSalida,
        @NotNull UUID habitacionId) {

    @AssertTrue(message = "La fecha de entrada debe ser anterior a la de salida")
    boolean rangoValido() {
        return fechaEntrada != null && fechaSalida != null && fechaEntrada.isBefore(fechaSalida);
    }
}
