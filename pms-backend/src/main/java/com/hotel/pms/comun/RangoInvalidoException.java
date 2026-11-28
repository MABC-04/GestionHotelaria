package com.hotel.pms.comun;

/** Rango de fechas imposible (por ejemplo, desde >= hasta). Se traduce a 400. */
public class RangoInvalidoException extends RuntimeException {

    public RangoInvalidoException(String mensaje) {
        super(mensaje);
    }
}
