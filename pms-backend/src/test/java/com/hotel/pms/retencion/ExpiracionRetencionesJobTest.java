package com.hotel.pms.retencion;

import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ExpiracionRetencionesJobTest {

    @Test
    @DisplayName("El job delegado procesa el lote de retenciones vencidas")
    void delegaEnServicio() {
        RetencionService servicio = Mockito.mock(RetencionService.class);

        new ExpiracionRetencionesJob(servicio).expirarVencidas();

        verify(servicio).expirarVencidas();
    }
}
