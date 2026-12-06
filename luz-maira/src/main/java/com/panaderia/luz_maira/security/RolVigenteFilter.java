package com.panaderia.luz_maira.security;

import java.io.IOException;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Patrón: filtro de seguridad (se ejecuta en cada solicitud, antes de revisar los permisos).
 * Si la sesión pertenece a un usuario al que el administrador le retiró el rol, la cierra:
 * la solicitud sigue como "sin sesión" (la API responde 401 y las páginas llevan al inicio).
 */
public class RolVigenteFilter extends OncePerRequestFilter {

    private final RolesRevocados revocados;

    public RolVigenteFilter(RolesRevocados revocados) {
        this.revocados = revocados;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain cadena)
            throws ServletException, IOException {
        Authentication actual = SecurityContextHolder.getContext().getAuthentication();
        if (actual != null && actual.getPrincipal() instanceof UsuarioAutenticado usuario && revocados.sesionVencida(usuario)) {
            SecurityContextHolder.clearContext();
            HttpSession sesion = req.getSession(false);
            if (sesion != null) {
                sesion.invalidate();
            }
        }
        cadena.doFilter(req, res);
    }
}
