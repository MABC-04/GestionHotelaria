package com.hotel.pms.reportes;

import java.math.BigDecimal;

/** Reservas e ingresos por canal de origen (HU-30). */
public record OrigenDto(String canal, long reservas, BigDecimal ingresos) {
}
