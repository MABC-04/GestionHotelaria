package com.hotel.pms.administracion;

import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Alta de usuario; la contraseña inicial solo existe durante esta petición. */
public record CrearUsuarioRequest(
        @NotBlank @Size(max = 60) String nombreUsuario,
        @NotBlank @Email @Size(max = 160) String correo,
        @NotNull UUID rolId,
        @NotBlank @Size(min = 10, max = 200) String contrasenaInicial) {
}
