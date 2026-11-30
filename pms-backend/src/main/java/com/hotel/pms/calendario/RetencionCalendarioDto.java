package com.hotel.pms.calendario;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Retención vigente visible en el calendario; no expone sesión ni usuario. */
public record RetencionCalendarioDto(
        UUID id,
        LocalDate entrada,
        LocalDate salida,
        OffsetDateTime expiraEn) {
}
