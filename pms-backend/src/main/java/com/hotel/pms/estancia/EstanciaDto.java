package com.hotel.pms.estancia;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.hotel.pms.folio.MovimientoFolioDto;

public record EstanciaDto(
        UUID id,
        ReservaEstanciaDto reserva,
        HabitacionEstanciaDto habitacion,
        OffsetDateTime llegadaReal,
        OffsetDateTime salidaReal,
        UUID folioId,
        String estadoFolio,
        BigDecimal saldo,
        List<MovimientoFolioDto> movimientos) {
}
