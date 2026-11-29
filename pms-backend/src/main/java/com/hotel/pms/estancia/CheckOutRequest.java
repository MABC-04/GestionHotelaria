package com.hotel.pms.estancia;

import jakarta.validation.constraints.Size;

/** Autorizaciones excepcionales que pueden acompañar la salida. */
public record CheckOutRequest(
        @Size(max = 500) String motivoSalidaTardia,
        @Size(max = 500) String motivoSaldoPendiente) {
}
