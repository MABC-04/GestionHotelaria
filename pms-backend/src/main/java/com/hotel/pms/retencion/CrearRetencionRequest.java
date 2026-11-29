package com.hotel.pms.retencion;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

public record CrearRetencionRequest(
        @NotNull UUID operacionId,
        @NotNull UUID habitacionId,
        @NotNull LocalDate fechaEntrada,
        @NotNull LocalDate fechaSalida) {

    @AssertTrue(message = "La fecha de entrada debe ser anterior a la de salida")
    public boolean isRangoValido() {
        return fechaEntrada != null && fechaSalida != null && fechaEntrada.isBefore(fechaSalida);
    }
}
