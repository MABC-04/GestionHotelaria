package com.hotel.pms.reserva;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Disparador sin estado; el límite transaccional pertenece al servicio. */
@Component
public class ExpiracionReservasJob {

    private final ReservaService reservas;

    public ExpiracionReservasJob(ReservaService reservas) {
        this.reservas = reservas;
    }

    @Scheduled(fixedDelayString = "${pms.reservas.expiracion.intervalo-ms:60000}")
    public void expirarVencidas() {
        reservas.expirarSinGarantiaVencidas();
    }
}
