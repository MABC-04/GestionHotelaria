package com.hotel.pms.comun;

/** Invariante de negocio violada; se traduce a 400. */
public class ReglaNegocioException extends RuntimeException {

    public ReglaNegocioException(String mensaje) {
        super(mensaje);
    }
}
