package com.hotel.pms.comun;

/** Habitación ya vendida en el rango solicitado; se traduce a 409. */
public class ConflictoReservaException extends RuntimeException {

    public ConflictoReservaException(String mensaje) {
        super(mensaje);
    }
}
