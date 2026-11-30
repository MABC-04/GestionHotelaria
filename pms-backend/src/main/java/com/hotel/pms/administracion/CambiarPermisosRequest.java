package com.hotel.pms.administracion;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Solicitud de reemplazo del conjunto de permisos de un rol. */
public record CambiarPermisosRequest(@NotNull List<@NotBlank String> permisos) {
}
