package com.hotel.pms.inventario;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Tarifa y su política de cancelación, en el contrato JSON de la API. */
public record TarifaDto(
        UUID id,
        String codigo,
        String nombre,
        String tipoCodigo,
        String plan,
        String politicaCodigo,
        Integer horasLimite,
        Integer cargoNoches,
        BigDecimal cargoPorcentaje,
        boolean reembolsable,
        Integer estanciaMinima,
        Integer estanciaMaxima,
        Integer cierreLlegadaDias,
        LocalDate vigenciaInicio,
        LocalDate vigenciaFin) {
}
