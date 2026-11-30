package com.hotel.pms.seguridad;

import java.util.List;
import java.util.UUID;

/** Estado mínimo de la sesión, siempre construido con permisos recargados. */
public record SesionDto(UUID id, String nombreUsuario, List<String> permisos) {
}
