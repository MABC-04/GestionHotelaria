package com.hotel.pms.administracion;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Entrada de auditoría con el usuario que la produjo (HU-27, RN-12). */
public record BitacoraDto(
        UUID id, String entidad, UUID entidadId, String campo, String valorAnterior,
        String valorNuevo, String accion, OffsetDateTime fecha, String usuario) {
}
