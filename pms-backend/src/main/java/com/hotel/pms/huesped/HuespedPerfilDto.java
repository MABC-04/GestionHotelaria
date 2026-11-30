package com.hotel.pms.huesped;

import java.util.List;

/** Vista operativa mínima del titular; excluye contacto y documentos (HU-09). */
public record HuespedPerfilDto(
        String nombre, String notas, String preferencias, boolean consentimientoDatos,
        boolean solicitudSupresion, boolean datosAnonimizados,
        List<EstanciaAnteriorDto> estanciasAnteriores) {

    public HuespedPerfilDto(
            String nombre, String notas, boolean consentimientoDatos,
            boolean solicitudSupresion, boolean datosAnonimizados,
            List<EstanciaAnteriorDto> estanciasAnteriores) {
        this(nombre, notas, null, consentimientoDatos, solicitudSupresion,
                datosAnonimizados, estanciasAnteriores);
    }
}
