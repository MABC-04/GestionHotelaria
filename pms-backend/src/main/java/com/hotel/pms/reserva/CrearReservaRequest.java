package com.hotel.pms.reserva;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Alta de reserva: la habitación viene preseleccionada desde disponibilidad. */
public record CrearReservaRequest(
        @NotNull UUID retencionId,
        @NotNull UUID habitacionId,
        @NotNull LocalDate fechaEntrada,
        @NotNull LocalDate fechaSalida,
        @NotNull UUID titularId,
        UUID canalId,
        @Min(1) int adultos,
        @Min(0) int ninos,
        @Min(0) @Max(100) BigDecimal descuentoPorcentaje,
        @NotBlank String tipoGarantia,
        AprobacionDescuento aprobacion) {

    /** Compatibilidad binaria de tests/consumidores Java previos; HTTP exige retencionId. */
    public CrearReservaRequest(UUID habitacionId, LocalDate fechaEntrada, LocalDate fechaSalida,
            UUID titularId, UUID canalId, int adultos, int ninos, BigDecimal descuentoPorcentaje,
            String tipoGarantia, AprobacionDescuento aprobacion) {
        this(null, habitacionId, fechaEntrada, fechaSalida, titularId, canalId,
                adultos, ninos, descuentoPorcentaje, tipoGarantia, aprobacion);
    }

    @AssertTrue(message = "La fecha de entrada debe ser anterior a la de salida")
    boolean rangoValido() {
        return fechaEntrada != null && fechaSalida != null && fechaEntrada.isBefore(fechaSalida);
    }

    public record AprobacionDescuento(
            @NotNull UUID aprobadoPor,
            @NotNull BigDecimal porcentajeAprobado,
            @NotBlank String justificacion) {
    }
}
