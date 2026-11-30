package com.hotel.pms.publico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.hotel.pms.comun.CredencialPublicaException;
import com.hotel.pms.publico.ContratoPublicoDto.SolicitudBusqueda;

@DisplayName("S5.2: credenciales y límites del contrato público")
class CredencialesPublicasServiceTest {

    @Test
    @DisplayName("solo acepta el esquema Publico y nunca extrae tokens de URL")
    void extraeExclusivamenteAuthorization() {
        assertEquals("secreto", CredencialesPublicasService.extraer("Publico secreto"));
        assertThrows(CredencialPublicaException.class,
                () -> CredencialesPublicasService.extraer(null));
        assertThrows(CredencialPublicaException.class,
                () -> CredencialesPublicasService.extraer("Bearer secreto"));
        assertThrows(CredencialPublicaException.class,
                () -> CredencialesPublicasService.extraer("Publico "));
        assertThrows(CredencialPublicaException.class,
                () -> CredencialesPublicasService.extraer("publico secreto"));
    }

    @Test
    @DisplayName("el hash almacenado es SHA-256 determinista y no contiene el token")
    void hashNoRevelaToken() {
        String token = "token-publico-que-no-debe-persistirse";
        String hash = CredencialesPublicasService.hash(token);

        assertEquals(64, hash.length());
        assertEquals(hash, CredencialesPublicasService.hash(token));
        assertFalse(hash.contains(token));
        assertTrue(hash.matches("[0-9a-f]{64}"));
    }

    @Test
    @DisplayName("la búsqueda rechaza rango inverso y más de 365 noches")
    void limitesBusqueda() {
        LocalDate entrada = LocalDate.of(2027, 1, 10);
        assertTrue(new SolicitudBusqueda(
                entrada, entrada.plusDays(1), 1, 0, null).rangoValido());
        assertTrue(new SolicitudBusqueda(
                entrada, entrada.plusDays(365), 1, 0, null).rangoValido());
        assertFalse(new SolicitudBusqueda(
                entrada, entrada, 1, 0, null).rangoValido());
        assertFalse(new SolicitudBusqueda(
                entrada, entrada.plusDays(366), 1, 0, null).rangoValido());
    }
}
