package com.hotel.pms.disponibilidad;

import java.time.LocalDate;
import java.util.List;

/** Respuesta de {@code GET /api/disponibilidad}. */
public record DisponibilidadDto(
        LocalDate desde,
        LocalDate hasta,
        Integer noches,
        String moneda,
        List<HabitacionDisponibleDto> habitaciones) {
}
