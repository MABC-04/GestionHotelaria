package com.hotel.pms.huesped;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.RecursoNoEncontradoException;

/** Perfil e historial del huésped titular de una reserva (HU-09, RN-15). */
@Service
public class HuespedService {

    private final JdbcClient jdbc;

    public HuespedService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public HuespedPerfilDto perfil(UUID reservaId) {
        UUID huespedId = jdbc.sql("SELECT titular_id FROM reserva WHERE id = :id")
                .param("id", reservaId)
                .query((rs, fila) -> rs.getObject("titular_id", UUID.class))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Reserva no encontrada: " + reservaId));

        HuespedPerfilDto perfil = jdbc.sql("""
                SELECT id, nombre, correo, telefono, documento, tipo_documento, notas,
                       consentimiento_datos, fecha_consentimiento, datos_personales,
                       solicitud_supresion, datos_anonimizados
                  FROM huesped WHERE id = :id
                """)
                .param("id", huespedId)
                .query((rs, fila) -> new HuespedPerfilDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("nombre"),
                        rs.getString("correo"),
                        rs.getString("telefono"),
                        rs.getString("documento"),
                        rs.getString("tipo_documento"),
                        rs.getString("notas"),
                        rs.getBoolean("consentimiento_datos"),
                        rs.getObject("fecha_consentimiento", LocalDate.class),
                        rs.getBoolean("datos_personales"),
                        rs.getBoolean("solicitud_supresion"),
                        rs.getBoolean("datos_anonimizados"),
                        List.of()))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Huésped no encontrado: " + huespedId));

        List<EstanciaAnteriorDto> historial = jdbc.sql("""
                SELECT r.codigo_confirmacion, r.fecha_entrada, r.fecha_salida, r.estado,
                       hab.numero, r.total
                  FROM reserva r
                  LEFT JOIN reserva_habitacion rh ON rh.reserva_id = r.id AND rh.habitacion_id IS NOT NULL
                  LEFT JOIN habitacion hab ON hab.id = rh.habitacion_id
                 WHERE r.titular_id = :id
                 ORDER BY r.fecha_entrada DESC, r.codigo_confirmacion
                """)
                .param("id", huespedId)
                .query((rs, fila) -> new EstanciaAnteriorDto(
                        rs.getString("codigo_confirmacion"),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class),
                        rs.getString("estado"),
                        rs.getString("numero"),
                        rs.getBigDecimal("total")))
                .list();
        return new HuespedPerfilDto(
                perfil.id(), perfil.nombre(), perfil.correo(), perfil.telefono(),
                perfil.documento(), perfil.tipoDocumento(), perfil.notas(),
                perfil.consentimientoDatos(), perfil.fechaConsentimiento(),
                perfil.datosPersonales(), perfil.solicitudSupresion(), perfil.datosAnonimizados(),
                historial);
    }
}
