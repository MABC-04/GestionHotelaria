package com.hotel.pms.administracion;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoOperacionException;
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
        bloquearAdministracion();
        ActorActual actor = exigir(usuario);
        if (UsuarioService.ROL_SISTEMA.equals(id)) {
            throw new ConflictoOperacionException("El rol SISTEMA está protegido");
        }
        RolDto anterior = jdbc.sql("SELECT id, nombre, permisos FROM rol WHERE id = :id")
                .param("id", id)
                .query((rs, fila) -> new RolDto(
                        rs.getObject("id", UUID.class), rs.getString("nombre"),
                        permisos(rs.getArray("permisos"))))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Rol no encontrado: " + id));

        LinkedHashSet<String> propuestos = new LinkedHashSet<>(solicitud.permisos());
        if (!Permisos.VALIDOS.containsAll(propuestos)) {
            throw new ReglaNegocioException("Uno o más permisos no pertenecen al catálogo del modelo");
        }
        List<String> ordenados = Permisos.VALIDOS.stream().filter(propuestos::contains).toList();
        if (!actor.permisos().containsAll(ordenados)) {
            throw new AccesoDenegadoException("No puede conceder permisos que no posee");
        }
        if (ordenados.equals(anterior.permisos())) {
            return anterior;
        }
        if (actor.rolId().equals(id) && !ordenados.contains("USUARIO_ADMINISTRAR")) {
            throw new ConflictoOperacionException("No puede retirar su propio acceso administrativo");
        }

        jdbc.sql("UPDATE rol SET permisos = CAST(:permisos AS text[]) WHERE id = :id")
                .param("permisos", ordenados.toArray(String[]::new))
                .param("id", id)
                .update();
        exigirAdministradorActivo();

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

    private void bloquearAdministracion() {
        jdbc.sql("LOCK TABLE rol IN SHARE ROW EXCLUSIVE MODE").update();
        jdbc.sql("LOCK TABLE usuario IN SHARE ROW EXCLUSIVE MODE").update();
    }

    private ActorActual exigir(UsuarioAutenticado usuario) {
        if (usuario == null) {
            throw new AccesoDenegadoException("Falta el permiso USUARIO_ADMINISTRAR");
        }
        ActorActual actor = jdbc.sql("""
                SELECT u.rol_id, r.permisos
                  FROM usuario u JOIN rol r ON r.id = u.rol_id
                 WHERE u.id = :id AND u.nombre_usuario = :nombre AND u.activo
                """)
                .param("id", usuario.id())
                .param("nombre", usuario.nombreUsuario())
                .query((rs, fila) -> new ActorActual(
                        rs.getObject("rol_id", UUID.class),
                        Set.copyOf(permisos(rs.getArray("permisos")))))
                .optional()
                .orElseThrow(() -> new AccesoDenegadoException("La sesión ya no está habilitada"));
        if (!actor.permisos().contains("USUARIO_ADMINISTRAR")) {
            throw new AccesoDenegadoException("Falta el permiso USUARIO_ADMINISTRAR");
        }
        return actor;
    }

    private void exigirAdministradorActivo() {
        long total = jdbc.sql("""
                SELECT count(*)
                  FROM usuario u JOIN rol r ON r.id = u.rol_id
                 WHERE u.activo AND 'USUARIO_ADMINISTRAR' = ANY(r.permisos)
                """)
                .query(Long.class)
                .single();
        if (total == 0) {
            throw new ConflictoOperacionException("Debe permanecer al menos un administrador activo");
        }
    }

    private static List<String> permisos(java.sql.Array array) throws java.sql.SQLException {
        if (array == null) {
            return List.of();
        }
        return Arrays.asList((String[]) array.getArray());
    }

    private record ActorActual(UUID rolId, Set<String> permisos) {
    }
}
