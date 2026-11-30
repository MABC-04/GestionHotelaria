package com.hotel.pms.seguridad;

import java.util.List;
import java.util.Set;

/**
 * Catálogo de permisos del modelo (EEnum `Permiso`). Debe coincidir con el
 * CHECK `rol_permisos_validos` vigente tras V6 (19 permisos); la base de datos
 * sigue siendo la autoridad.
 */
public final class Permisos {

    public static final List<String> VALIDOS = List.of(
            "RESERVA_CREAR", "RESERVA_MODIFICAR", "RESERVA_CANCELAR",
            "DESCUENTO_APLICAR", "DESCUENTO_APROBAR",
            "CHECKIN_REALIZAR", "CHECKOUT_REALIZAR", "FOLIO_MODIFICAR",
            "HABITACION_ESTADO_CAMBIAR", "TARIFA_MODIFICAR",
            "CIERRE_EJECUTAR", "EXCEPCION_CIERRE",
            "USUARIO_ADMINISTRAR", "REPORTE_VER", "OVERBOOKING_HABILITAR",
            "RESERVA_CONFIRMAR",
            "ESTANCIA_LEER", "FOLIO_LEER", "ESTANCIA_EXCEPCION_AUTORIZAR");

    private static final Set<String> CONJUNTO = Set.copyOf(VALIDOS);

    private Permisos() {
    }

    public static boolean valido(String permiso) {
        return CONJUNTO.contains(permiso);
    }
}
