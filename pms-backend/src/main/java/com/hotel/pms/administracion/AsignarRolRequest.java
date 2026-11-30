package com.hotel.pms.administracion;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record AsignarRolRequest(@NotNull UUID rolId) {
}
