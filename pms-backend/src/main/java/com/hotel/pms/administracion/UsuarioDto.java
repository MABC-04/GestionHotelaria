package com.hotel.pms.administracion;

import java.util.List;
import java.util.UUID;

/** Usuario con su rol y permisos efectivos (HU-26). */
public record UsuarioDto(
        UUID id, String nombreUsuario, String correo, boolean activo,
        UUID rolId, String rolNombre, List<String> permisos) {
}
