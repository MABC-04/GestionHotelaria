package com.hotel.pms.folio;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PagoRequest(
        @NotNull UUID operacionId,
        @NotNull MetodoPago metodo,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 10, fraction = 2) BigDecimal monto,
        @Size(max = 500) String referencia) {
}
