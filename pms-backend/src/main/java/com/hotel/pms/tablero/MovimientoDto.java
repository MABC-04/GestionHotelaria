package com.hotel.pms.tablero;

/** Llegada o salida del día en el tablero de operación. */
public record MovimientoDto(
        String codigoConfirmacion,
        String huesped,
        String habitaciones,
        String estado) {
}
