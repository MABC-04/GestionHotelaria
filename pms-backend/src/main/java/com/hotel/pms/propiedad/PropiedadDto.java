package com.hotel.pms.propiedad;

import java.time.LocalDate;
import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * Configuración de la propiedad según el contrato JSON de la API.
 *
 * <p>Las horas se serializan como {@code HH:mm} y las fechas como
 * {@code YYYY-MM-DD} (convención definida para la Fase 0).</p>
 */
public record PropiedadDto(
        String nombre,
        String moneda,
        String zonaHoraria,
        @JsonFormat(pattern = "HH:mm") LocalTime horaCheckIn,
        @JsonFormat(pattern = "HH:mm") LocalTime horaCheckOut,
        @JsonFormat(pattern = "HH:mm") LocalTime horaLimiteSinGarantia,
        LocalDate fechaOperativa) {
}
