package com.hotel.pms.folio;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record MovimientoFolioDto(
        UUID id,
        UUID operacionId,
        String tipo,
        String concepto,
        MetodoPago metodo,
        String referencia,
        BigDecimal monto,
        OffsetDateTime fecha) {
}
