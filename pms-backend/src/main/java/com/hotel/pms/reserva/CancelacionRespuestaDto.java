package com.hotel.pms.reserva;

import java.math.BigDecimal;
import java.util.UUID;

/** Resultado de cancelar: cargo aplicado y estado final. */
public record CancelacionRespuestaDto(UUID id, String estado, BigDecimal cargo) {
}
