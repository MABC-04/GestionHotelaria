package com.hotel.pms.limpieza;

import java.time.LocalDate;
import java.util.UUID;

public record TareaLimpiezaDto(
        UUID habitacionId,
        String numero,
        int piso,
        EstadoLimpieza estado,
        LocalDate proximaLlegadaConfirmada) {
}
