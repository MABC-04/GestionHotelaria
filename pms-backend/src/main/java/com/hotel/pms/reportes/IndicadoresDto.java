package com.hotel.pms.reportes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Panel de indicadores base: ocupación, ADR, RevPAR y origen (HU-30). */
public record IndicadoresDto(
        LocalDate desde, LocalDate hasta, String moneda,
        long habitacionesDisponibles, long nochesVendidas, BigDecimal ocupacionPorcentaje,
        BigDecimal ingresos, BigDecimal adr, BigDecimal revpar, long cancelaciones,
        List<OrigenDto> porCanal) {
}
