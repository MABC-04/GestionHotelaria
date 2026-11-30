package com.hotel.pms.calendario;

import java.util.List;
import java.util.UUID;

/** Fila de una habitación y sus intervalos semiabiertos [entrada, salida). */
public record FilaCalendarioDto(
        UUID id,
        String numero,
        Integer piso,
        String tipo,
        List<OcupacionCalendarioDto> ocupaciones,
        List<RetencionCalendarioDto> retenciones) {
}
