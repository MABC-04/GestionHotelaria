package com.hotel.pms.comun;

/** Falta un permiso para la operación; se traduce a 403. */
public class AccesoDenegadoException extends RuntimeException {

    public AccesoDenegadoException(String mensaje) {
        super(mensaje);
    }
}
