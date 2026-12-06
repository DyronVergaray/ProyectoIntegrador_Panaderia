package com.panaderia.luz_maira.config;

import java.io.IOException;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.panaderia.luz_maira.service.MonitoreoService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Mide cuánto tarda cada petición a /api y se la cuenta a MonitoreoService:
 *   - Más de 1 s  -> WARN "Consulta lenta: 6.8 s (GET /api/...)"
 *   - Respuestas 5xx -> cuentan como solicitud fallida (porcentaje de fallos por hora)
 *   - Respuestas 401/403/429 en el inicio de sesión -> cuentan como acceso fallido (posible ataque)
 * Va primero de todos los filtros (HIGHEST_PRECEDENCE) para medir también lo que tarda la seguridad.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LatenciaFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(LatenciaFilter.class);
    private static final long LENTA_MS = 1000;       // umbral de "Tiempo de respuesta": más de 1000 ms es crítico en la tabla

    private final MonitoreoService monitoreo;

    public LatenciaFilter(MonitoreoService monitoreo) {
        this.monitoreo = monitoreo;
    }

    /** Solo se mide la API: las imágenes, CSS y JS no interesan. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long inicio = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long milisegundos = (System.nanoTime() - inicio) / 1_000_000;
            int estado = response.getStatus();
            String ruta = request.getMethod() + " " + request.getRequestURI();

            if (milisegundos >= LENTA_MS) {
                log.warn("Consulta lenta: {} s ({})", String.format(Locale.US, "%.1f", milisegundos / 1000.0), ruta);
            }
            monitoreo.registrarSolicitud(estado >= 500);
            if (request.getRequestURI().startsWith("/api/login") && (estado == 401 || estado == 403 || estado == 429)) {
                monitoreo.registrarAccesoFallido();
            }
        }
    }
}
