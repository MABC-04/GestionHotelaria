package com.hotel.pms.seguridad;

import java.util.List;
import java.util.UUID;

/** Respuesta del login con el JWT y los permisos del usuario. */
public record TokenRespuesta(
        String token,
        String tipo,
        String nombreUsuario,
        UUID id,
        List<String> permisos) {
}
