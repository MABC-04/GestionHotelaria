package com.hotel.pms.comun;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorApi> conflicto(DataIntegrityViolationException ex) {
        if (esSolapamiento(ex)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorApi("CONFLICTO_SOLAPAMIENTO",
                            "Esa habitación ya está vendida en esas fechas.", Map.of()));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorApi("CONFLICTO_INTEGRIDAD",
                        "La operación viola una restricción de integridad.", Map.of()));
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

    private static boolean esSolapamiento(Throwable ex) {
        for (Throwable actual = ex; actual != null; actual = actual.getCause()) {
            if (actual instanceof SQLException sqlEx && "23P01".equals(sqlEx.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
