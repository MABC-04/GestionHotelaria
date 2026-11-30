package com.hotel.pms.inventario;

import jakarta.validation.constraints.NotNull;

/** Activación o desactivación explícita de una tarifa. */
public record CambiarEstadoTarifaRequest(@NotNull Boolean activa) {
}
