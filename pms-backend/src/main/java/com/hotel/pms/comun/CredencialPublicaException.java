package com.hotel.pms.comun;

/** Una credencial pública no existe, venció, fue revocada o no tiene alcance. */
public class CredencialPublicaException extends RuntimeException {
    public CredencialPublicaException(String mensaje) {
        super(mensaje);
    }
}
