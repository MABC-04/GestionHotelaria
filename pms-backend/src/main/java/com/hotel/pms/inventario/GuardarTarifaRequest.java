package com.hotel.pms.inventario;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Datos completos para crear o modificar una tarifa y sus noches. */
public record GuardarTarifaRequest(
        @NotBlank @Size(max = 30) String codigo,
        @NotBlank @Size(max = 80) String nombre,
        @NotBlank @Size(max = 20) String tipoCodigo,
        @NotBlank @Size(max = 30) String politicaCodigo,
        @NotBlank @Pattern(regexp = "SOLO_HABITACION|DESAYUNO|MEDIA_PENSION")
        String plan,
        @NotNull LocalDate vigenciaInicio,
        @NotNull LocalDate vigenciaFin,
        @NotNull @Min(1) Integer estanciaMinima,
        @NotNull @Min(0) Integer estanciaMaxima,
        @NotNull @Min(0) @Max(3650) Integer cierreLlegadaDias,
        @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal montoPorNoche,
        @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal impuestoPorcentaje,
        @Min(0) @Max(3650) Integer cierreSalidaDias) {

    public GuardarTarifaRequest(String codigo, String nombre, String tipoCodigo,
            String politicaCodigo, String plan, LocalDate vigenciaInicio,
            LocalDate vigenciaFin, Integer estanciaMinima, Integer estanciaMaxima,
            Integer cierreLlegadaDias, BigDecimal montoPorNoche,
            BigDecimal impuestoPorcentaje) {
        this(codigo, nombre, tipoCodigo, politicaCodigo, plan, vigenciaInicio,
                vigenciaFin, estanciaMinima, estanciaMaxima, cierreLlegadaDias,
                montoPorNoche, impuestoPorcentaje, 0);
    }
}
