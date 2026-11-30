package com.hotel.pms.publico;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

@RestController
@RequestMapping("/api/pre-registros")
public class PreRegistroOperativoController {
    private final JdbcClient jdbc;

    public PreRegistroOperativoController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<ResumenPreRegistro> listar(
            @RequestParam(required = false) String estado,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains("ESTANCIA_LEER")) {
            throw new AccesoDenegadoException("Falta el permiso ESTANCIA_LEER");
        }
        return jdbc.sql("""
                SELECT pr.id, r.codigo_confirmacion, r.fecha_entrada,
                       pr.estado, pr.llegada_estimada
                  FROM pre_registro pr
                  JOIN reserva r ON r.id = pr.reserva_id
                 WHERE (:estado IS NULL OR pr.estado = :estado)
                 ORDER BY r.fecha_entrada, r.codigo_confirmacion
                 LIMIT 500
                """).param("estado", estado == null || estado.isBlank()
                        ? null : estado.trim().toUpperCase())
                .query((rs, fila) -> new ResumenPreRegistro(
                        rs.getObject("id", UUID.class),
                        rs.getString("codigo_confirmacion"),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getString("estado"),
                        rs.getObject("llegada_estimada", LocalTime.class))).list();
    }

    public record ResumenPreRegistro(UUID id, String codigoConfirmacion,
            LocalDate fechaEntrada, String estado, LocalTime llegadaEstimada) {
    }
}
