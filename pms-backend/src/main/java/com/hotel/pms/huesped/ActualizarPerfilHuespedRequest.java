package com.hotel.pms.huesped;

import jakarta.validation.constraints.Size;

/** Campos operativos editables; {@code null} elimina el valor existente. */
public record ActualizarPerfilHuespedRequest(
        @Size(max = 2000) String notas,
        @Size(max = 1000) String preferencias) {
}
