package com.hotel.pms.comun;

/** Conflicto entre la transición solicitada y el estado vigente de la reserva. */
public class ConflictoEstadoReservaException extends RuntimeException {

    public ConflictoEstadoReservaException(String mensaje) {
        super(mensaje);
    }
}
