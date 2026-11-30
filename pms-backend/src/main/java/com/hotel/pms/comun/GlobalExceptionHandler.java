package com.hotel.pms.comun;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import jakarta.validation.ConstraintViolationException;

/**
 * Traduce los fallos de persistencia y validación al contrato HTTP de la API.
 *
 * <p>La violación de la restricción de exclusión ({@code SQLState 23P01}) es el
 * caso importante: la carrera la decide PostgreSQL y el servicio solo la
 * convierte en un {@code 409} que la interfaz podrá explicar al huésped.</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ErrorApi> noAutenticado(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorApi("NO_AUTENTICADO", "Credenciales no válidas.", Map.of()));
    }

    @ExceptionHandler(CredencialPublicaException.class)
    ResponseEntity<ErrorApi> credencialPublica(CredencialPublicaException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorApi("CREDENCIAL_PUBLICA_INVALIDA",
                        "La credencial pública no es válida.", Map.of()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorApi> conflicto(DataIntegrityViolationException ex) {
        String estado = estadoSql(ex);
        if ("23P01".equals(estado)) {
            if (esSolapamientoTarifa(ex)) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(new ErrorApi("CONFLICTO_TARIFA_SOLAPADA",
                                "Ya existe una tarifa activa para ese tipo, plan y vigencia.",
                                Map.of()));
            }
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorApi("CONFLICTO_SOLAPAMIENTO",
                            "Esa habitación ya está vendida en esas fechas.", Map.of()));
        }
        if ("23503".equals(estado)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorApi("NO_ENCONTRADO",
                            "El recurso solicitado no existe.", Map.of()));
        }
        if ("23505".equals(estado) || "23514".equals(estado)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorApi("CONFLICTO_OPERACION",
                            "La operación no es compatible con el estado actual.", Map.of()));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorApi("CONFLICTO_INTEGRIDAD",
                        "La operación viola una restricción de integridad.", Map.of()));
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ErrorApi> persistencia(DataAccessException ex) {
        String estado = estadoSql(ex);
        if ("23P01".equals(estado)) {
            if (esSolapamientoTarifa(ex)) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(new ErrorApi("CONFLICTO_TARIFA_SOLAPADA",
                                "Ya existe una tarifa activa para ese tipo, plan y vigencia.",
                                Map.of()));
            }
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorApi("CONFLICTO_SOLAPAMIENTO",
                            "Esa habitación ya está ocupada o retenida en esas fechas.", Map.of()));
        }
        if ("P0002".equals(estado) || "23503".equals(estado)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorApi("NO_ENCONTRADO",
                            "El recurso solicitado no existe.", Map.of()));
        }
        if ("55000".equals(estado) || "23505".equals(estado) || "23514".equals(estado)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorApi("CONFLICTO_OPERACION",
                            "La operación no es compatible con el estado actual.", Map.of()));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorApi("CONFLICTO_PERSISTENCIA",
                        "No se pudo completar la operación.", Map.of()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorApi> validacion(MethodArgumentNotValidException ex) {
        Map<String, String> campos = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            campos.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return ResponseEntity.badRequest()
                .body(new ErrorApi("VALIDACION", "La solicitud contiene datos inválidos.", campos));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ErrorApi> validacion(ConstraintViolationException ex) {
        Map<String, String> campos = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(violacion ->
                campos.putIfAbsent(violacion.getPropertyPath().toString(), violacion.getMessage()));
        return ResponseEntity.badRequest()
                .body(new ErrorApi("VALIDACION", "La solicitud contiene datos inválidos.", campos));
    }

    @ExceptionHandler(ConflictoReservaException.class)
    ResponseEntity<ErrorApi> conflictoReserva(ConflictoReservaException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorApi("CONFLICTO_SOLAPAMIENTO", ex.getMessage(), Map.of()));
    }

    @ExceptionHandler(ConflictoEstadoReservaException.class)
    ResponseEntity<ErrorApi> conflictoEstadoReserva(ConflictoEstadoReservaException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorApi("CONFLICTO_ESTADO_RESERVA", ex.getMessage(), Map.of()));
    }

    @ExceptionHandler(ConflictoOperacionException.class)
    ResponseEntity<ErrorApi> conflictoOperacion(ConflictoOperacionException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorApi("CONFLICTO_OPERACION", ex.getMessage(), Map.of()));
    }

    @ExceptionHandler(ResultadoIdempotenteNoRevelableException.class)
    ResponseEntity<ErrorApi> resultadoIdempotenteNoRevelable(
            ResultadoIdempotenteNoRevelableException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorApi("RESULTADO_IDEMPOTENTE_NO_REVELABLE",
                        ex.getMessage(), Map.of("recuperable", "conserve las credenciales de la respuesta original")));
    }

    @ExceptionHandler(ReglaNegocioException.class)
    ResponseEntity<ErrorApi> reglaNegocio(ReglaNegocioException ex) {
        return ResponseEntity.badRequest()
                .body(new ErrorApi("REGLA_VIOLADA", ex.getMessage(), Map.of()));
    }

    @ExceptionHandler(AccesoDenegadoException.class)
    ResponseEntity<ErrorApi> accesoDenegado(AccesoDenegadoException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorApi("SIN_PERMISO", ex.getMessage(), Map.of()));
    }

    @ExceptionHandler(RangoInvalidoException.class)
    ResponseEntity<ErrorApi> rangoInvalido(RangoInvalidoException ex) {
        return ResponseEntity.badRequest()
                .body(new ErrorApi("RANGO_INVALIDO", ex.getMessage(), Map.of()));
    }

    @ExceptionHandler(RecursoNoEncontradoException.class)
    ResponseEntity<ErrorApi> noEncontrado(RecursoNoEncontradoException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorApi("NO_ENCONTRADO", ex.getMessage(), Map.of()));
    }

    private static String estadoSql(Throwable ex) {
        for (Throwable actual = ex; actual != null; actual = actual.getCause()) {
            if (actual instanceof SQLException sqlEx && sqlEx.getSQLState() != null) {
                return sqlEx.getSQLState();
            }
        }
        return null;
    }

    private static boolean esSolapamientoTarifa(Throwable ex) {
        for (Throwable actual = ex; actual != null; actual = actual.getCause()) {
            if (actual.getMessage() != null
                    && actual.getMessage().contains("tarifa_activa_sin_solape")) {
                return true;
            }
        }
        return false;
    }
}
