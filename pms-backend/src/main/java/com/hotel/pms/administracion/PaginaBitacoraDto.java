package com.hotel.pms.administracion;

import java.util.List;

/** Página estable de auditoría ordenada por fecha e identificador descendentes. */
public record PaginaBitacoraDto(
        List<BitacoraDto> contenido,
        int pagina,
        int tamano,
        long totalElementos,
        int totalPaginas,
        boolean primera,
        boolean ultima) {
}
