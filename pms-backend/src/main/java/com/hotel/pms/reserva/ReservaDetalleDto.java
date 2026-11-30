package com.hotel.pms.reserva;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Ficha completa de una reserva. */
public record ReservaDetalleDto(
        UUID id,
        String codigoConfirmacion,
        LocalDate fechaEntrada,
        LocalDate fechaSalida,
        String estado,
        String titular,
        Integer adultos,
        Integer ninos,
        BigDecimal descuentoPorcentaje,
        BigDecimal total,
        String tipoGarantia,
        LocalTime horaLimiteLlegada,
        String politicaCancelacion,
        BigDecimal cargoCancelacion,
        String motivoCancelacion,
        List<LineaReservaDto> lineas,
        String estadoPago,
        String estadoPreRegistro,
        String estadoNotificaciones) {
}
