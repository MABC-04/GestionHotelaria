package com.hotel.pms.huesped;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Perfil del titular de una reserva, con notas e historial (RN-15, HU-09). */
public record HuespedPerfilDto(
        UUID id, String nombre, String correo, String telefono, String documento,
        String tipoDocumento, String notas, boolean consentimientoDatos,
        LocalDate fechaConsentimiento, boolean datosPersonales, boolean solicitudSupresion,
        boolean datosAnonimizados, List<EstanciaAnteriorDto> estanciasAnteriores) {
}
