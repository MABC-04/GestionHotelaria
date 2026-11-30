package com.hotel.pms.seguridad;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Carga usuarios y permisos desde las tablas `usuario` y `rol` del seed. */
@Service
public class UsuarioDetailsService implements UserDetailsService {

    private static final String SQL = """
            SELECT u.id, u.clave_hash, u.activo, r.permisos
              FROM usuario u
              JOIN rol r ON r.id = u.rol_id
             WHERE u.nombre_usuario = :nombre
            """;

    private final JdbcClient jdbc;

    public UsuarioDetailsService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String nombre) throws UsernameNotFoundException {
        return jdbc.sql(SQL)
                .param("nombre", nombre)
                .query((rs, fila) -> {
                    List<String> permisos = Arrays.asList((String[]) rs.getArray("permisos").getArray());
                    return User.withUsername(nombre)
                            .password(rs.getString("clave_hash"))
                            .authorities(permisos.toArray(String[]::new))
                            .disabled(!rs.getBoolean("activo"))
                            .build();
                })
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Usuario desconocido: " + nombre));
    }

    /** Id del usuario, necesario para el claim del JWT y la bitácora. */
    public UUID buscarId(String nombre) {
        return jdbc.sql("SELECT id FROM usuario WHERE nombre_usuario = :nombre")
                .param("nombre", nombre)
                .query((rs, fila) -> rs.getObject(1, UUID.class))
                .single();
    }

    /**
     * Recarga la identidad y sus permisos vigentes para cada petición JWT.
     * La consulta exige simultáneamente id, sujeto y cuenta activa.
     */
    public UsuarioAutenticado cargarAutenticado(UUID id, String nombre) {
        return jdbc.sql("""
                SELECT u.id, u.nombre_usuario, r.permisos
                  FROM usuario u
                  JOIN rol r ON r.id = u.rol_id
                 WHERE u.id = :id
                   AND u.nombre_usuario = :nombre
                   AND u.activo
                """)
                .param("id", id)
                .param("nombre", nombre)
                .query((rs, fila) -> new UsuarioAutenticado(
                        rs.getObject("id", UUID.class),
                        rs.getString("nombre_usuario"),
                        Arrays.asList((String[]) rs.getArray("permisos").getArray())))
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Sesión no válida"));
    }
}
