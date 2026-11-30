package com.hotel.pms.administracion;

import java.util.List;
import java.util.UUID;

/** Rol con sus permisos asignados (HU-26). */
public record RolDto(UUID id, String nombre, List<String> permisos) {
}
