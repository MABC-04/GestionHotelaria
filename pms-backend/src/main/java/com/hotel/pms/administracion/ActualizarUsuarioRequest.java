package com.hotel.pms.administracion;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/** Datos editables de una identidad; no admite secretos ni estado o rol. */
public record ActualizarUsuarioRequest(
        @Size(min = 1, max = 60) String nombreUsuario,
        @Email @Size(min = 1, max = 160) String correo) {
}
