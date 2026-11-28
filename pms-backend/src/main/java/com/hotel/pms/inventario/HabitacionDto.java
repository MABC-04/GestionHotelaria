package com.hotel.pms.inventario;

import java.util.UUID;

/** Habitación del inventario, en el contrato JSON de la API. */
public record HabitacionDto(
        UUID id,
        UUID tipoId,
        String numero,
        Integer piso,
        String tipoCodigo,
        String tipoNombre,
        String estadoLimpieza,
        boolean fueraDeServicio) {
}
