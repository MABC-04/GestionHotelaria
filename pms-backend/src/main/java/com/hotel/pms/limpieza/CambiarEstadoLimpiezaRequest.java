package com.hotel.pms.limpieza;

import jakarta.validation.constraints.NotNull;

public record CambiarEstadoLimpiezaRequest(@NotNull EstadoLimpieza estado) {
}
