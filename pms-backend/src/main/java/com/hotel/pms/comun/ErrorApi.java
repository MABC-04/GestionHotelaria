package com.hotel.pms.comun;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Cuerpo de error de la API, siempre en español. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ErrorApi(String codigo, String mensaje, Map<String, String> campos) {
}
