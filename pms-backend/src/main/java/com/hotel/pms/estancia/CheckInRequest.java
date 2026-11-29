package com.hotel.pms.estancia;

import jakarta.validation.constraints.Size;

/** Motivos independientes para las dos excepciones posibles del check-in. */
public record CheckInRequest(
        @Size(max = 500) String motivoLlegadaAnticipada,
        @Size(max = 500) String motivoEstadoHabitacion) {
}
