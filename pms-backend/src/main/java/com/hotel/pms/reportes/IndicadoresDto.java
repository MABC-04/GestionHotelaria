package com.hotel.pms.reportes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Panel de indicadores base: ocupación, ADR, RevPAR y origen (HU-30). */
public record IndicadoresDto(
        LocalDate desde, LocalDate hasta, String moneda,
        long habitacionesDisponibles, long nochesVendidas, BigDecimal ocupacionPorcentaje,
        BigDecimal ingresos, BigDecimal adr, BigDecimal revpar, long cancelaciones,
        List<OrigenDto> porCanal,
        long habitacionesNocheDisponibles,
        long habitacionesNocheReales,
        long habitacionesNocheProyectadas,
        BigDecimal ingresoAlojamientoReal,
        BigDecimal ingresoAlojamientoProyectado,
        boolean ingresosIncluyenImpuestos,
        boolean descuentosAplicados,
        String criterioFueraDeServicio,
        List<TendenciaDto> tendencias) {

    public IndicadoresDto(
            LocalDate desde, LocalDate hasta, String moneda,
            long habitacionesDisponibles, long nochesVendidas, BigDecimal ocupacionPorcentaje,
            BigDecimal ingresos, BigDecimal adr, BigDecimal revpar, long cancelaciones,
            List<OrigenDto> porCanal) {
        this(desde, hasta, moneda, habitacionesDisponibles, nochesVendidas,
                ocupacionPorcentaje, ingresos, adr, revpar, cancelaciones, porCanal,
                habitacionesDisponibles * java.time.temporal.ChronoUnit.DAYS.between(desde, hasta),
                0, nochesVendidas, BigDecimal.ZERO, ingresos,
                false, true, "ESTADO_ACTUAL", List.of());
    }
}
