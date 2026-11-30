package com.hotel.pms.seguridad;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;

/** Cadena de filtros stateless: JWT para todo excepto salud y login. */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    DaoAuthenticationProvider proveedor(UserDetailsService usuarios, PasswordEncoder codificador) {
        var proveedor = new DaoAuthenticationProvider();
        proveedor.setUserDetailsService(usuarios);
        proveedor.setPasswordEncoder(codificador);
        return proveedor;
    }

    @Bean
    AuthenticationManager authenticationManager(DaoAuthenticationProvider proveedor) {
        return new ProviderManager(proveedor);
    }

    @Bean
    SecurityFilterChain cadena(HttpSecurity http, JwtAuthenticationFilter jwt) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sesion -> sesion.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errores -> errores
                        .authenticationEntryPoint((peticion, respuesta, ex) ->
                                respuesta.sendError(HttpServletResponse.SC_UNAUTHORIZED))
                        .accessDeniedHandler((peticion, respuesta, ex) ->
                                respuesta.sendError(HttpServletResponse.SC_FORBIDDEN)))
                .authorizeHttpRequests(reglas -> reglas
                        .requestMatchers("/health", "/actuator/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers("/api/publico/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/propiedad").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/reservas/*/perfil")
                                .hasAuthority("ESTANCIA_LEER")
                        .requestMatchers(HttpMethod.PUT, "/api/reservas/*/perfil")
                                 .hasAuthority("RESERVA_MODIFICAR")
                        .requestMatchers(HttpMethod.POST, "/api/reservas/*/no-show")
                                .hasAuthority("RESERVA_MODIFICAR")
                        .requestMatchers(HttpMethod.GET, "/api/pre-registros")
                                .hasAuthority("ESTANCIA_LEER")
                        .requestMatchers(HttpMethod.POST, "/api/tarifas")
                                .hasAuthority("TARIFA_MODIFICAR")
                        .requestMatchers(HttpMethod.PATCH, "/api/tarifas/**")
                                .hasAuthority("TARIFA_MODIFICAR")
                        .requestMatchers("/api/bitacora", "/api/reportes/**")
                                .hasAuthority("REPORTE_VER")
                        .requestMatchers("/api/roles/**", "/api/usuarios/**", "/api/permisos/**")
                                .hasAuthority("USUARIO_ADMINISTRAR")
                        .anyRequest().authenticated())
                .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
