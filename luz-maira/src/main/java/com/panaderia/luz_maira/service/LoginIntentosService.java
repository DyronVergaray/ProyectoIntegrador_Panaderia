package com.panaderia.luz_maira.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

/**
 * Protección contra adivinar contraseñas: cuenta los inicios de sesión fallidos por correo.
 * Tras MAX_INTENTOS fallos seguidos, ese correo queda bloqueado BLOQUEO minutos.
 * Los datos viven en memoria (se reinician al apagar la aplicación), suficiente para este proyecto.
 */
@Service
public class LoginIntentosService {

    public static final int MAX_INTENTOS = 5;
    public static final Duration BLOQUEO = Duration.ofMinutes(15);

    /** Fallos acumulados de un correo y, si ya llegó al límite, hasta cuándo está bloqueado. */
    private static final class Registro {
        int fallos;
        Instant bloqueadoHasta;
    }

    private final Map<String, Registro> registros = new ConcurrentHashMap<>();

    /** Minutos (redondeados hacia arriba) que faltan para poder intentar de nuevo; 0 si no está bloqueado. */
    public synchronized long minutosDeBloqueo(String email) {
        Registro r = registros.get(email);
        if (r == null || r.bloqueadoHasta == null) {
            return 0;
        }
        long segundos = Duration.between(Instant.now(), r.bloqueadoHasta).getSeconds();
        if (segundos <= 0) {
            registros.remove(email);          // el bloqueo terminó: vuelve a tener todos sus intentos
            return 0;
        }
        return (segundos + 59) / 60;
    }

    /** Anota un fallo. Devuelve cuántos intentos le quedan (0 = quedó bloqueado). */
    public synchronized int registrarFallo(String email) {
        Registro r = registros.computeIfAbsent(email, k -> new Registro());
        r.fallos++;
        if (r.fallos >= MAX_INTENTOS) {
            r.bloqueadoHasta = Instant.now().plus(BLOQUEO);
            return 0;
        }
        return MAX_INTENTOS - r.fallos;
    }

    /** Inicio de sesión correcto: se borra el contador. */
    public void limpiar(String email) {
        registros.remove(email);
    }
}
