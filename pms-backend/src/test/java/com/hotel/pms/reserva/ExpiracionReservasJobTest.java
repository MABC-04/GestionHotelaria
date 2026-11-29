package com.hotel.pms.reserva;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ExpiracionReservasJobTest {

    @Test
    @DisplayName("El job programado delega la expiración RN-06 al servicio")
    void delegaExpiracion() {
        ReservaService reservas = mock(ReservaService.class);

        new ExpiracionReservasJob(reservas).expirarVencidas();

        verify(reservas).expirarSinGarantiaVencidas();
    }
}
