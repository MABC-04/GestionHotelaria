package com.hotel.pms.publico;

import java.io.IOException;
import java.time.Clock;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Límite local de defensa; no conserva tokens ni datos personales en claro. */
@Component
public class LimiteAbusoPublicoFilter extends OncePerRequestFilter {
    private static final int MAXIMO_CLAVES = 20_000;
    private final Map<String, Ventana> ventanas = new ConcurrentHashMap<>();
    private final Clock reloj;

    public LimiteAbusoPublicoFilter(Clock reloj) {
        this.reloj = reloj;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest peticion) {
        return !peticion.getRequestURI().startsWith("/api/publico/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest peticion,
            HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        long minuto = reloj.millis() / 60_000;
        String autorizacion = peticion.getHeader("Authorization");
        String identidad = peticion.getRemoteAddr() + "|"
                + (autorizacion == null ? "anonimo"
                        : CredencialesPublicasService.hash(autorizacion));
        String clave = minuto + "|" + identidad;
        int limite = peticion.getRequestURI().endsWith("/sesiones") ? 10 : 60;
        Ventana ventana = ventanas.computeIfAbsent(clave,
                ignorada -> new Ventana(minuto));
        if (ventana.conteo().incrementAndGet() > limite) {
            respuesta.setStatus(429);
            respuesta.setContentType(MediaType.APPLICATION_JSON_VALUE);
            respuesta.getWriter().write(
                    "{\"codigo\":\"LIMITE_ABUSO\",\"mensaje\":\"Demasiadas solicitudes.\",\"detalles\":{}}");
            return;
        }
        if (ventanas.size() > MAXIMO_CLAVES) {
            Iterator<Map.Entry<String, Ventana>> iterador = ventanas.entrySet().iterator();
            while (iterador.hasNext()) {
                if (iterador.next().getValue().minuto() < minuto - 1) {
                    iterador.remove();
                }
            }
        }
        cadena.doFilter(peticion, respuesta);
    }

    private record Ventana(long minuto, AtomicInteger conteo) {
        Ventana(long minuto) {
            this(minuto, new AtomicInteger());
        }
    }
}
