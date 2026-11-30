package com.hotel.pms.publico;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class ContratoPublicoDto {
    private ContratoPublicoDto() {
    }

    public record SolicitudBusqueda(
            @NotNull LocalDate fechaEntrada,
            @NotNull LocalDate fechaSalida,
            @Min(1) @Max(20) int adultos,
            @Min(0) @Max(20) int ninos,
            @Size(max = 20) String tipoCodigo) {
        @AssertTrue(message = "La fecha de entrada debe ser anterior a la de salida")
        public boolean rangoValido() {
            return fechaEntrada != null && fechaSalida != null
                    && fechaEntrada.isBefore(fechaSalida)
                    && !fechaSalida.isAfter(fechaEntrada.plusDays(365));
        }
    }

    public record Opcion(
            String tipoCodigo, String tipoNombre, String tarifaCodigo,
            String politicaCodigo, int estanciaMinima, int estanciaMaxima,
            int cierreLlegadaDias, int cierreSalidaDias, int disponibles,
            BigDecimal subtotal, BigDecimal impuestos, BigDecimal total,
            String moneda) {
    }

    public record Disponibilidad(
            LocalDate fechaEntrada, LocalDate fechaSalida, int noches,
            List<Opcion> opciones) {
    }

    public record SesionCreada(String token, String esquemaAutorizacion,
            RetencionActual retencion) {
    }

    public record RetencionActual(
            String estado, long segundosRestantes, LocalDate fechaEntrada,
            LocalDate fechaSalida, String tipoCodigo) {
    }

    public record CrearReserva(
            @NotBlank @Size(max = 120) String nombre,
            @NotBlank @Email @Size(max = 160) String correo,
            @Size(max = 40) String telefono,
            @NotNull @Min(1) @Max(20) Integer adultos,
            @NotNull @Min(0) @Max(20) Integer ninos,
            @NotNull @AssertTrue(message = "Debe aceptar el tratamiento de datos para reservar")
            Boolean aceptaTratamientoDatos,
            Boolean aceptaComunicaciones) {
    }

    public record ReservaCreada(
            String estado, BigDecimal total, String moneda,
            String credencialPago, String credencialConsulta) {
    }

    public record EstadoReserva(
            String estado, String codigoConfirmacion, String estadoComunicacion) {
    }

    public record Checkout(String estado, String urlCheckout,
            BigDecimal importe, String moneda) {
    }

    public record PreRegistro(
            String estado, LocalTime llegadaEstimada, boolean aceptaCondiciones,
            String versionTerminos) {
    }

    public record CompletarPreRegistro(
            LocalTime llegadaEstimada,
            @NotNull Boolean aceptaCondiciones,
            @NotBlank @Size(max = 40) String versionTerminos) {
    }
}
