package com.hotel.pms.tablero;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Resumen operativo de un día para la portada. */
public record TableroDto(
        LocalDate fecha,
        long habitacionesTotales,
        long ocupadas,
        long libres,
        BigDecimal porcentajeOcupacion,
        Map<String, Long> porEstadoLimpieza,
        List<MovimientoDto> llegadas,
        List<MovimientoDto> salidas) {
}
