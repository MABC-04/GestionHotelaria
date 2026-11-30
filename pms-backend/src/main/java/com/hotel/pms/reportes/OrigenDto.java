package com.hotel.pms.reportes;

import java.math.BigDecimal;

/** Reservas, habitaciones-noche e ingreso de alojamiento por canal. */
public record OrigenDto(
        String canal,
        long reservas,
        BigDecimal ingresos,
        long habitacionesNocheReales,
        long habitacionesNocheProyectadas,
        BigDecimal ingresoAlojamientoReal,
        BigDecimal ingresoAlojamientoProyectado) {

    public OrigenDto(String canal, long reservas, BigDecimal ingresos) {
        this(canal, reservas, ingresos, 0, 0, BigDecimal.ZERO, ingresos);
    }
}
