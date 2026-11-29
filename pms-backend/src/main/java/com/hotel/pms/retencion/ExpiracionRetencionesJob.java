package com.hotel.pms.retencion;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Job separado de la liberación RN-06 de reservas sin garantía. */
@Component
public class ExpiracionRetencionesJob {

    private final RetencionService retenciones;

    public ExpiracionRetencionesJob(RetencionService retenciones) {
        this.retenciones = retenciones;
    }

    @Scheduled(fixedDelayString = "${pms.retenciones.expiracion.intervalo-ms:60000}")
    public void expirarVencidas() {
        retenciones.expirarVencidas();
    }
}
