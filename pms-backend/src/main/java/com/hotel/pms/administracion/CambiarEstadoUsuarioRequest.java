package com.hotel.pms.administracion;

import jakarta.validation.constraints.NotNull;

public record CambiarEstadoUsuarioRequest(@NotNull Boolean activo) {
}
