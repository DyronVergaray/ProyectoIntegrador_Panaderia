package com.panaderia.luz_maira.config;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;

import com.panaderia.luz_maira.security.RolVigenteFilter;
import com.panaderia.luz_maira.security.RolesRevocados;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Permisos por rol. Roles de la tabla Roles: Cliente, Cajero, Almacenero, Despachador, Entregador, Administrador.
 * - Páginas HTML: cada rol solo entra a las suyas (si no, vuelve a index.html).
 * - API (/api/...): responde 401 si no hay sesión y 403 si el rol no corresponde.
 */
@Configuration
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain cadenaDeFiltros(HttpSecurity http, RolesRevocados revocados) throws Exception {
        http.addFilterAfter(new RolVigenteFilter(revocados), SecurityContextHolderFilter.class)   // cierra la sesión de quien perdió su rol
            .csrf(csrf -> csrf.disable())   // la API usa JSON y sesión del mismo origen; ver README
            .authorizeHttpRequests(auth -> auth
                // ----- Público -----
                .requestMatchers("/", "/index.html", "/css/**", "/js/**", "/img/**", "/favicon.ico", "/error").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/login", "/api/login/2fa", "/api/registro", "/api/logout").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/categorias", "/api/productos", "/api/productos/favoritos", "/api/promociones").permitAll()   // catálogo visible sin iniciar sesión
                .requestMatchers(HttpMethod.HEAD, "/api/categorias", "/api/productos", "/api/productos/favoritos", "/api/promociones").permitAll()   // UptimeRobot revisa con HEAD (monitoreo)

                // ----- API por rol -----
                .requestMatchers(HttpMethod.GET, "/api/me").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/me/clave").authenticated()   // cambiar la propia contraseña: cualquier rol con sesión
                .requestMatchers("/api/2fa/**").authenticated()                  // verificación en 2 pasos: cualquier rol con sesión
                .requestMatchers("/api/productos/**").hasAnyRole("Administrador", "Almacenero")   // crear, editar, eliminar, imagen (el almacenero gestiona el stock igual que el admin)
                .requestMatchers("/api/tipos-pedido").hasAnyRole("Cliente", "Cajero")
                .requestMatchers(HttpMethod.POST, "/api/pedidos").hasAnyRole("Cliente", "Cajero")
                .requestMatchers(HttpMethod.POST, "/api/personalizados").hasRole("Cliente")
                .requestMatchers(HttpMethod.GET, "/api/personalizados/mias").hasRole("Cliente")
                .requestMatchers(HttpMethod.PUT, "/api/personalizados/*/cancelar").hasRole("Cliente")
                .requestMatchers("/api/calificaciones/**").hasRole("Cliente")
                .requestMatchers(HttpMethod.GET, "/api/pedidos/mios").hasRole("Cliente")
                .requestMatchers(HttpMethod.GET, "/api/pedidos").hasRole("Administrador")   // historial completo: la cajera usa /api/caja/ventas (solo presenciales)
                .requestMatchers(HttpMethod.GET, "/api/pedidos/*").hasAnyRole("Cliente", "Cajero", "Administrador", "Almacenero", "Despachador", "Entregador")
                .requestMatchers(HttpMethod.GET, "/api/stock").hasAnyRole("Almacenero", "Administrador")
                .requestMatchers("/api/materias/**", "/api/proveedores/**").hasAnyRole("Almacenero", "Administrador")   // listar, crear, editar, imagen
                .requestMatchers("/api/asignaciones/**", "/api/movimientos/**", "/api/solicitudes/**", "/api/ingresos-productos/**").hasAnyRole("Almacenero", "Administrador")
                .requestMatchers("/api/despacho/**").hasRole("Despachador")        // pedidos Virtuales
                .requestMatchers("/api/entregas/**").hasRole("Entregador")         // Delivery y Personalizados
                .requestMatchers("/api/usuarios/**", "/api/roles", "/api/dashboard/**", "/api/entregadores/**", "/api/vehiculos/**", "/api/promociones/**", "/api/personalizados/**", "/api/personalizados").hasRole("Administrador")
                .requestMatchers("/api/caja/**").hasRole("Cajero")                 // historial presencial y reporte de fin de turno
                .requestMatchers("/api/**").denyAll()

                // ----- Documentación de la API (Swagger): solo el administrador -----
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").hasRole("Administrador")

                // ----- Páginas por rol -----
                .requestMatchers("/catalogo.html", "/personalizado.html").hasRole("Cliente")
                .requestMatchers("/historial.html").hasRole("Cliente")
                .requestMatchers("/cajera.html", "/caja-historial.html").hasRole("Cajero")
                .requestMatchers("/almacen-*.html").hasAnyRole("Almacenero", "Administrador")
                .requestMatchers("/despachador.html").hasRole("Despachador")
                .requestMatchers("/entregador.html").hasRole("Entregador")
                .requestMatchers("/admin-productos.html").hasAnyRole("Administrador", "Almacenero")   // mismo panel de productos para ambos
                .requestMatchers("/admin-*.html").hasRole("Administrador")
                .anyRequest().authenticated())
            .exceptionHandling(errores -> errores
                // Sin sesión: la API responde 401; las páginas llevan al inicio con el panel de login abierto
                .authenticationEntryPoint((req, res, ex) -> responder(req, res, 401, "Debes iniciar sesión", "/index.html?login=1"))
                // Con sesión pero sin permiso
                .accessDeniedHandler((req, res, ex) -> responder(req, res, 403, "No tienes permiso para esta acción", "/index.html?sinpermiso=1")));
        return http.build();
    }

    private void responder(HttpServletRequest req, HttpServletResponse res, int codigo, String mensaje, String redireccion) throws IOException {
        if (codigo == 403) {
            log.warn("Acceso denegado (403): {} {}", req.getMethod(), req.getRequestURI());
        }
        if (req.getRequestURI().startsWith("/api/")) {
            res.setStatus(codigo);
            res.setContentType("application/json;charset=UTF-8");
            res.getWriter().write("{\"error\":\"" + mensaje + "\"}");
        } else {
            res.sendRedirect(redireccion);
        }
    }

    /** Las contraseñas se guardan con BCrypt (nunca en texto plano). */
    @Bean
    PasswordEncoder codificadorDeClaves() {
        return new BCryptPasswordEncoder();
    }
}
