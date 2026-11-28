package com.hotel.pms.reserva;

import jakarta.validation.constraints.NotBlank;

/** Motivo de la cancelación (RN-12 obliga a registrar el cambio). */
public record CancelarReservaRequest(@NotBlank String motivo) {
}
