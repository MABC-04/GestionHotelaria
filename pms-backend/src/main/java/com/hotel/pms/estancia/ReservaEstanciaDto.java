package com.hotel.pms.estancia;

import java.time.LocalDate;
import java.util.UUID;

public record ReservaEstanciaDto(
        UUID id,
        String codigoConfirmacion,
        String estado,
        LocalDate fechaEntrada,
        LocalDate fechaSalida) {
}
