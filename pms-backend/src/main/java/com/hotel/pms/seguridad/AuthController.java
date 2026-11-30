package com.hotel.pms.seguridad;

import java.util.List;
import java.util.UUID;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import jakarta.validation.Valid;

/** Endpoint público de autenticación. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager autenticador;
    private final UsuarioDetailsService usuarios;
    private final JwtService jwt;

    public AuthController(AuthenticationManager autenticador, UsuarioDetailsService usuarios, JwtService jwt) {
        this.autenticador = autenticador;
        this.usuarios = usuarios;
        this.jwt = jwt;
    }

    @PostMapping("/login")
    public TokenRespuesta login(@Valid @RequestBody CredencialesRequest solicitud) {
        autenticador.authenticate(
                new UsernamePasswordAuthenticationToken(solicitud.nombreUsuario(), solicitud.clave()));
        UserDetails usuario = usuarios.loadUserByUsername(solicitud.nombreUsuario());
        UUID id = usuarios.buscarId(solicitud.nombreUsuario());
        List<String> permisos = usuario.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
        return new TokenRespuesta(
                jwt.generar(new UsuarioAutenticado(id, solicitud.nombreUsuario(), permisos)),
                "Bearer", solicitud.nombreUsuario(), id, permisos);
    }

    @GetMapping("/sesion")
    public SesionDto sesion(@AuthenticationPrincipal UsuarioAutenticado usuario) {
        return new SesionDto(usuario.id(), usuario.nombreUsuario(), usuario.permisos());
    }
}
