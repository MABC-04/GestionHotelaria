package com.hotel.pms.administracion;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.seguridad.Permisos;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/** Administración de roles y usuarios (HU-26). */
@Service
public class RolService {

    private static final String SQL_ROLES = """
            SELECT id, nombre, permisos FROM rol ORDER BY nombre
            """;

    private static final String SQL_USUARIOS = """
            SELECT u.id, u.nombre_usuario, u.correo, u.activo,
                   r.id AS rol_id, r.nombre AS rol_nombre, r.permisos
              FROM usuario u
              JOIN rol r ON r.id = u.rol_id
             ORDER BY u.nombre_usuario
            """;

    private final JdbcClient jdbc;

    public RolService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<RolDto> roles() {
        return jdbc.sql(SQL_ROLES)
                .query((rs, fila) -> new RolDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("nombre"),
                        permisos(rs.getArray("permisos"))))
                .list();
    }

    @Transactional(readOnly = true)
    public List<UsuarioDto> usuarios() {
        return jdbc.sql(SQL_USUARIOS)
                .query((rs, fila) -> new UsuarioDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("nombre_usuario"),
                        rs.getString("correo"),
                        rs.getBoolean("activo"),
                        rs.getObject("rol_id", UUID.class),
                        rs.getString("rol_nombre"),
                        permisos(rs.getArray("permisos"))))
                .list();
    }

    @Transactional
    public RolDto cambiarPermisos(UUID id, CambiarPermisosRequest solicitud, UsuarioAutenticado usuario) {
        exigir(usuario);
        RolDto anterior = roles().stream()
                .filter(rol -> rol.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new RecursoNoEncontradoException("Rol no encontrado: " + id));

        LinkedHashSet<String> propuestos = new LinkedHashSet<>(solicitud.permisos());
        if (!Permisos.VALIDOS.containsAll(propuestos)) {
            throw new ReglaNegocioException("Uno o más permisos no pertenecen al catálogo del modelo");
        }
        List<String> ordenados = Permisos.VALIDOS.stream().filter(propuestos::contains).toList();
        if (ordenados.equals(anterior.permisos())) {
            return anterior;
        }

        jdbc.sql("UPDATE rol SET permisos = CAST(:permisos AS text[]) WHERE id = :id")
                .param("permisos", ordenados.toArray(String[]::new))
                .param("id", id)
                .update();

        jdbc.sql("""
                INSERT INTO bitacora (id, usuario_id, entidad, entidad_id, campo, valor_anterior, valor_nuevo, accion)
                VALUES (:id, :usuario, 'rol', :entidad, 'permisos', :anterior, :nuevo, 'PERMISOS')
                """)
                .param("id", UUID.randomUUID())
                .param("usuario", usuario.id())
                .param("entidad", id)
                .param("anterior", String.join(", ", anterior.permisos()))
                .param("nuevo", String.join(", ", ordenados))
                .update();

        return new RolDto(id, anterior.nombre(), ordenados);
    }

    private void exigir(UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains("USUARIO_ADMINISTRAR")) {
            throw new AccesoDenegadoException("Falta el permiso USUARIO_ADMINISTRAR");
        }
    }

    private static List<String> permisos(java.sql.Array array) throws java.sql.SQLException {
        if (array == null) {
            return List.of();
        }
        return Arrays.asList((String[]) array.getArray());
    }
}
