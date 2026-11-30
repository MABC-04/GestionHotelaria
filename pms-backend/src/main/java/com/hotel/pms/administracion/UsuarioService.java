package com.hotel.pms.administracion;

import java.sql.Array;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/** Administración transaccional de usuarios del catálogo HU-26. */
@Service
public class UsuarioService {

    static final UUID USUARIO_SISTEMA = UUID.fromString("00000000-0000-0000-0000-000000000803");
    static final UUID ROL_SISTEMA = UUID.fromString("00000000-0000-0000-0000-000000000703");
    private static final String NOMBRE_SISTEMA = "sistema_job";

    private static final String SQL_USUARIO = """
            SELECT u.id, u.nombre_usuario, u.correo, u.activo,
                   r.id AS rol_id, r.nombre AS rol_nombre, r.permisos
              FROM usuario u
              JOIN rol r ON r.id = u.rol_id
             WHERE u.id = :id
            """;

    private final JdbcClient jdbc;
    private final PasswordEncoder codificador;

    public UsuarioService(JdbcClient jdbc, PasswordEncoder codificador) {
        this.jdbc = jdbc;
        this.codificador = codificador;
    }

    @Transactional
    public UsuarioDto crear(CrearUsuarioRequest solicitud, UsuarioAutenticado actor) {
        bloquearAdministracion();
        Set<String> permisosActor = exigirActorVigente(actor);
        validarNombreNoReservado(solicitud.nombreUsuario());
        RolActual rol = buscarRol(solicitud.rolId());
        exigirSubconjunto(rol.permisos(), permisosActor);
        if (rol.id().equals(ROL_SISTEMA)) {
            throw new ReglaNegocioException("El rol SISTEMA está reservado");
        }

        UUID id;
        do {
            id = UUID.randomUUID();
        } while (id.equals(USUARIO_SISTEMA));
        jdbc.sql("""
                INSERT INTO usuario (id, rol_id, nombre_usuario, correo, activo, clave_hash)
                VALUES (:id, :rol, :nombre, :correo, true, :clave)
                """)
                .param("id", id)
                .param("rol", rol.id())
                .param("nombre", solicitud.nombreUsuario())
                .param("correo", solicitud.correo())
                .param("clave", codificador.encode(solicitud.contrasenaInicial()))
                .update();
        auditar(actor.id(), id, "usuario", null, "creado", "CREAR");
        return buscarUsuario(id);
    }

    @Transactional
    public UsuarioDto actualizar(UUID id, ActualizarUsuarioRequest solicitud, UsuarioAutenticado actor) {
        bloquearAdministracion();
        exigirActorVigente(actor);
        UsuarioDto anterior = buscarUsuarioModificable(id);
        if (solicitud.nombreUsuario() == null && solicitud.correo() == null) {
            throw new ReglaNegocioException("Debe indicar al menos un dato para modificar");
        }
        if ((solicitud.nombreUsuario() != null && solicitud.nombreUsuario().isBlank())
                || (solicitud.correo() != null && solicitud.correo().isBlank())) {
            throw new ReglaNegocioException("Los datos del usuario no pueden estar vacíos");
        }
        String nombre = solicitud.nombreUsuario() == null ? anterior.nombreUsuario() : solicitud.nombreUsuario();
        String correo = solicitud.correo() == null ? anterior.correo() : solicitud.correo();
        validarNombreNoReservado(nombre);
        if (nombre.equals(anterior.nombreUsuario()) && correo.equals(anterior.correo())) {
            return anterior;
        }
        jdbc.sql("UPDATE usuario SET nombre_usuario = :nombre, correo = :correo WHERE id = :id")
                .param("nombre", nombre)
                .param("correo", correo)
                .param("id", id)
                .update();
        auditar(actor.id(), id, "datos", null, "modificados", "MODIFICAR");
        return buscarUsuario(id);
    }

    @Transactional
    public UsuarioDto asignarRol(
            UUID id, AsignarRolRequest solicitud, UsuarioAutenticado actor) {
        bloquearAdministracion();
        Set<String> permisosActor = exigirActorVigente(actor);
        UsuarioDto anterior = buscarUsuarioModificable(id);
        RolActual rol = buscarRol(solicitud.rolId());
        if (rol.id().equals(ROL_SISTEMA)) {
            throw new ReglaNegocioException("El rol SISTEMA está reservado");
        }
        exigirSubconjunto(rol.permisos(), permisosActor);
        if (anterior.rolId().equals(rol.id())) {
            return anterior;
        }
        if (id.equals(actor.id()) && !rol.permisos().contains("USUARIO_ADMINISTRAR")) {
            throw new ConflictoOperacionException("No puede retirar su propio acceso administrativo");
        }
        jdbc.sql("UPDATE usuario SET rol_id = :rol WHERE id = :id")
                .param("rol", rol.id())
                .param("id", id)
                .update();
        exigirAdministradorActivo();
        auditar(actor.id(), id, "rol", anterior.rolId().toString(), rol.id().toString(), "ASIGNAR_ROL");
        return buscarUsuario(id);
    }

    @Transactional
    public UsuarioDto cambiarEstado(
            UUID id, CambiarEstadoUsuarioRequest solicitud, UsuarioAutenticado actor) {
        bloquearAdministracion();
        exigirActorVigente(actor);
        UsuarioDto anterior = buscarUsuarioModificable(id);
        boolean activo = solicitud.activo();
        if (anterior.activo() == activo) {
            return anterior;
        }
        if (id.equals(actor.id()) && !activo) {
            throw new ConflictoOperacionException("No puede desactivar su propia cuenta");
        }
        jdbc.sql("UPDATE usuario SET activo = :activo WHERE id = :id")
                .param("activo", activo)
                .param("id", id)
                .update();
        exigirAdministradorActivo();
        auditar(actor.id(), id, "activo", Boolean.toString(anterior.activo()),
                Boolean.toString(activo), activo ? "ACTIVAR" : "DESACTIVAR");
        return buscarUsuario(id);
    }

    private void bloquearAdministracion() {
        jdbc.sql("LOCK TABLE rol IN SHARE ROW EXCLUSIVE MODE").update();
        jdbc.sql("LOCK TABLE usuario IN SHARE ROW EXCLUSIVE MODE").update();
    }

    private Set<String> exigirActorVigente(UsuarioAutenticado actor) {
        if (actor == null) {
            throw new AccesoDenegadoException("Falta el permiso USUARIO_ADMINISTRAR");
        }
        Set<String> permisos = jdbc.sql("""
                SELECT r.permisos
                  FROM usuario u JOIN rol r ON r.id = u.rol_id
                 WHERE u.id = :id AND u.nombre_usuario = :nombre AND u.activo
                """)
                .param("id", actor.id())
                .param("nombre", actor.nombreUsuario())
                .query((rs, fila) -> Set.copyOf(permisos(rs.getArray("permisos"))))
                .optional()
                .orElseThrow(() -> new AccesoDenegadoException("La sesión ya no está habilitada"));
        if (!permisos.contains("USUARIO_ADMINISTRAR")) {
            throw new AccesoDenegadoException("Falta el permiso USUARIO_ADMINISTRAR");
        }
        return permisos;
    }

    private void exigirSubconjunto(List<String> propuestos, Set<String> actor) {
        if (!actor.containsAll(propuestos)) {
            throw new AccesoDenegadoException("No puede asignar permisos que no posee");
        }
    }

    private RolActual buscarRol(UUID id) {
        return jdbc.sql("SELECT id, nombre, permisos FROM rol WHERE id = :id")
                .param("id", id)
                .query((rs, fila) -> new RolActual(
                        rs.getObject("id", UUID.class), rs.getString("nombre"),
                        permisos(rs.getArray("permisos"))))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Rol no encontrado: " + id));
    }

    private UsuarioDto buscarUsuarioModificable(UUID id) {
        if (USUARIO_SISTEMA.equals(id)) {
            throw new ConflictoOperacionException("La identidad técnica está protegida");
        }
        return buscarUsuario(id);
    }

    private UsuarioDto buscarUsuario(UUID id) {
        return jdbc.sql(SQL_USUARIO)
                .param("id", id)
                .query((rs, fila) -> new UsuarioDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("nombre_usuario"),
                        rs.getString("correo"),
                        rs.getBoolean("activo"),
                        rs.getObject("rol_id", UUID.class),
                        rs.getString("rol_nombre"),
                        permisos(rs.getArray("permisos"))))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado: " + id));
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

    private void auditar(UUID actor, UUID entidad, String campo,
            String anterior, String nuevo, String accion) {
        jdbc.sql("""
                INSERT INTO bitacora
                    (id, usuario_id, entidad, entidad_id, campo, valor_anterior, valor_nuevo, accion)
                VALUES (:id, :actor, 'usuario', :entidad, :campo, :anterior, :nuevo, :accion)
                """)
                .param("id", UUID.randomUUID())
                .param("actor", actor)
                .param("entidad", entidad)
                .param("campo", campo)
                .param("anterior", anterior)
                .param("nuevo", nuevo)
                .param("accion", accion)
                .update();
    }

    private static void validarNombreNoReservado(String nombre) {
        if (NOMBRE_SISTEMA.equalsIgnoreCase(nombre)) {
            throw new ReglaNegocioException("La identidad técnica está reservada");
        }
    }

    static List<String> permisos(Array array) throws SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }

    private record RolActual(UUID id, String nombre, List<String> permisos) {
    }
}
