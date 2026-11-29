package com.hotel.pms.retencion;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record RetencionDto(
        UUID id,
        UUID habitacionId,
        LocalDate fechaEntrada,
        LocalDate fechaSalida,
        String estado,
        OffsetDateTime creadaEn,
        OffsetDateTime expiraEn,
        UUID reservaId,
        long segundosRestantes) {
}
