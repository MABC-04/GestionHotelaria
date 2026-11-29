package com.hotel.pms.folio;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record ComprobanteDto(
        UUID folioId,
        UUID estanciaId,
        String codigoReserva,
        String habitacion,
        String estado,
        BigDecimal saldo,
        OffsetDateTime llegadaReal,
        OffsetDateTime salidaReal,
        boolean fiscal,
        String leyenda,
        List<MovimientoFolioDto> movimientos) {
}
