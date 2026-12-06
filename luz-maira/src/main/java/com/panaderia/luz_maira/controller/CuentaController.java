package com.panaderia.luz_maira.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.panaderia.luz_maira.model.CambioClaveForm;
import com.panaderia.luz_maira.security.UsuarioAutenticado;
import com.panaderia.luz_maira.service.LoginIntentosService;
import com.panaderia.luz_maira.service.UsuarioService;

import jakarta.validation.Valid;

/**
 * Responsabilidad: acciones que cada usuario hace sobre SU propia cuenta (cualquier rol con sesión iniciada).
 *   POST /api/me/clave -> cambia la contraseña. Pide la actual y limita los intentos fallidos
 *                         (con la sesión robada, adivinar la actual sería la única forma de seguir).
 */
@RestController
@RequestMapping("/api/me")
public class CuentaController {

    private final UsuarioService servicio;
    private final LoginIntentosService intentos;

    public CuentaController(UsuarioService servicio, LoginIntentosService intentos) {
        this.servicio = servicio;
        this.intentos = intentos;
    }

    @PostMapping("/clave")
    public Map<String, String> cambiarClave(@Valid @RequestBody CambioClaveForm form, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        String llave = "cambio-clave:" + usuario.getId();
        long minutos = intentos.minutosDeBloqueo(llave);
        if (minutos > 0) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Demasiados intentos fallidos. Intenta de nuevo en " + minutos + " minutos.");
        }
        if (!servicio.claveActualCorrecta(usuario.getId(), form.actual())) {
            int quedan = intentos.registrarFallo(llave);
            if (quedan == 0) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Demasiados intentos fallidos. Intenta de nuevo más tarde.");
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La contraseña actual no es correcta. Te " + (quedan == 1 ? "queda 1 intento." : "quedan " + quedan + " intentos."));
        }
        intentos.limpiar(llave);
        servicio.cambiarMiClave(usuario.getId(), form.nueva());
        return Map.of("mensaje", "Contraseña actualizada correctamente");
    }
}
