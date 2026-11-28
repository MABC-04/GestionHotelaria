package com.hotel.pms.seguridad;

import java.util.List;
import java.util.UUID;

/** Principal que viaja en el JWT y se inyecta en los controladores. */
public record UsuarioAutenticado(UUID id, String nombreUsuario, List<String> permisos) {
}
