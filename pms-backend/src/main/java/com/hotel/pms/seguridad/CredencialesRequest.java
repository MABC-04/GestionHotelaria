package com.hotel.pms.seguridad;

import jakarta.validation.constraints.NotBlank;

/** Credenciales del login. */
public record CredencialesRequest(
        @NotBlank String nombreUsuario,
        @NotBlank String clave) {
}
