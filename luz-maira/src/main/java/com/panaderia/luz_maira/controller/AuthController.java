package com.panaderia.luz_maira.controller;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.panaderia.luz_maira.model.LoginForm;
import com.panaderia.luz_maira.model.UsuarioForm;
import com.panaderia.luz_maira.security.DbUserDetailsService;
import com.panaderia.luz_maira.security.UsuarioAutenticado;
import com.panaderia.luz_maira.service.LoginIntentosService;
import com.panaderia.luz_maira.service.UsuarioService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

/** /api/login, /api/logout, /api/me y /api/registro (cuenta de cliente). */
@RestController
@RequestMapping("/api")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final DbUserDetailsService usuarios;
    private final PasswordEncoder codificador;
    private final UsuarioService servicio;
    private final LoginIntentosService intentos;
    private final HttpSessionSecurityContextRepository repositorio = new HttpSessionSecurityContextRepository();

    public AuthController(DbUserDetailsService usuarios, PasswordEncoder codificador, UsuarioService servicio, LoginIntentosService intentos) {
        this.usuarios = usuarios;
        this.codificador = codificador;
        this.servicio = servicio;
        this.intentos = intentos;
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginForm form, HttpServletRequest req, HttpServletResponse res) {
        String email = form.email().trim().toLowerCase();

        // Después de 5 fallos seguidos el correo queda bloqueado unos minutos (aunque ahora escriba bien la clave)
        long minutos = intentos.minutosDeBloqueo(email);
        if (minutos > 0) {
            log.warn("Inicio de sesión bloqueado por intentos fallidos: {}", email);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Demasiados intentos fallidos. Intenta de nuevo en " + minutos + (minutos == 1 ? " minuto." : " minutos."));
        }

        UsuarioAutenticado usuario;
        try {
            usuario = (UsuarioAutenticado) usuarios.loadUserByUsername(email);
        } catch (UsernameNotFoundException e) {
            throw credencialesInvalidas(email);
        }
        if (!codificador.matches(form.password(), usuario.getPassword())) {
            throw credencialesInvalidas(email);
        }
        intentos.limpiar(email);

        if (req.getSession(false) != null) {
            req.changeSessionId();      // evita reutilizar una sesión anterior
        }
        usuario.eraseCredentials();
        SecurityContext contexto = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
        contexto.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(usuario, null, usuario.getAuthorities()));
        SecurityContextHolder.getContextHolderStrategy().setContext(contexto);
        repositorio.saveContext(contexto, req, res);      // guarda el inicio de sesión en la sesión HTTP
        log.info("Inicio de sesión: {} ({})", usuario.getUsername(), usuario.getRol());
        return datos(usuario);
    }

    @PostMapping("/logout")
    public Map<String, String> logout(HttpServletRequest req) {
        SecurityContextHolder.clearContext();
        HttpSession sesion = req.getSession(false);
        if (sesion != null) {
            sesion.invalidate();
        }
        return Map.of("mensaje", "Sesión cerrada");
    }

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal UsuarioAutenticado usuario) {
        return datos(usuario);
    }

    @PostMapping("/registro")
    public ResponseEntity<Map<String, Object>> registro(@Valid @RequestBody UsuarioForm form) {
        int id = servicio.registrarCliente(form);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", id, "mensaje", "Cuenta creada correctamente"));
    }

    private Map<String, Object> datos(UsuarioAutenticado u) {
        return Map.of("id", u.getId(), "nombre", u.getNombre(), "rol", u.getRol(), "panel", u.getPanel());
    }

    /** Suma un fallo al correo (existan o no) y avisa cuántos intentos le quedan. */
    private ResponseStatusException credencialesInvalidas(String email) {
        int quedan = intentos.registrarFallo(email);
        log.warn("Intento de inicio de sesión fallido (quedan {})", quedan);
        if (quedan == 0) {
            return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Demasiados intentos fallidos. Intenta de nuevo en "
                    + LoginIntentosService.BLOQUEO.toMinutes() + " minutos.");
        }
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos. Te " + (quedan == 1 ? "queda 1 intento." : "quedan " + quedan + " intentos."));
    }
}
