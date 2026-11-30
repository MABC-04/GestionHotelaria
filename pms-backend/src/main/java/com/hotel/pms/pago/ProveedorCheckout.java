package com.hotel.pms.pago;

import java.math.BigDecimal;

public interface ProveedorCheckout {
    SesionCheckout crear(String claveIdempotencia, BigDecimal importe,
            String moneda, String referenciaInterna);

    SesionCheckout consultar(String referenciaCheckout);

    void expirar(String referenciaCheckout);

    void reembolsar(String claveIdempotencia, String referenciaPago,
            BigDecimal importe, String moneda);

    void verificarFirma(String cuerpo, String firma);

    record SesionCheckout(String referencia, String url) {
    }
}
