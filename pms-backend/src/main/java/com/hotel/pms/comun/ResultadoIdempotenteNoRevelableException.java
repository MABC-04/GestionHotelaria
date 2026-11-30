package com.hotel.pms.comun;

/**
 * La operación ya terminó, pero sus credenciales de una sola entrega no pueden
 * reconstruirse porque únicamente se conserva su hash.
 */
public class ResultadoIdempotenteNoRevelableException extends RuntimeException {
    public ResultadoIdempotenteNoRevelableException(String mensaje) {
        super(mensaje);
    }
}
