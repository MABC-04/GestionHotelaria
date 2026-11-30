package com.hotel.pms.noshow;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NoShowJob {
    private final NoShowService servicio;

    public NoShowJob(NoShowService servicio) {
        this.servicio = servicio;
    }

    @Scheduled(cron = "${pms.no-show.cron:0 */15 * * * *}")
    public void ejecutar() {
        servicio.registrarAutomaticos();
    }
}
