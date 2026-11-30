package com.hotel.pms.reportes;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Indicadores diarios para representar tendencia real y proyectada. */
public record TendenciaDto(
        LocalDate fecha,
        long habitacionesNocheDisponibles,
        long habitacionesNocheReales,
        long habitacionesNocheProyectadas,
        BigDecimal ingresoAlojamientoReal,
        BigDecimal ingresoAlojamientoProyectado) {
}
