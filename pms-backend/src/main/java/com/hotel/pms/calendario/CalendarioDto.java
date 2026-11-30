package com.hotel.pms.calendario;

import java.time.LocalDate;
import java.util.List;

/** Vista de calendario de una propiedad. {@code hasta} es siempre exclusiva. */
public record CalendarioDto(
        LocalDate desde,
        LocalDate hasta,
        LocalDate fechaOperativa,
        String zonaHoraria,
        List<FilaCalendarioDto> habitaciones) {
}
