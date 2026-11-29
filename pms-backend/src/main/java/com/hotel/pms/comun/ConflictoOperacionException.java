package com.hotel.pms.comun;

/** La operación contradice el estado actual o una operación idempotente previa. */
public class ConflictoOperacionException extends RuntimeException {

    public ConflictoOperacionException(String mensaje) {
        super(mensaje);
    }
}
