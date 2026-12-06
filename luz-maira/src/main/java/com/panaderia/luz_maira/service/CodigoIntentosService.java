package com.panaderia.luz_maira.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

/**
 * Protección contra adivinar el código de 3 dígitos de un pedido (despachador y entregador).
 * Cuenta los códigos incorrectos POR PEDIDO (no por usuario, así cambiar de cuenta no ayuda a un atacante).
 * Tras MAX_INTENTOS fallos seguidos, el pedido queda bloqueado BLOQUEO minutos.
 * Patrón igual a LoginIntentosService: los datos viven en memoria y se reinician al apagar la aplicación.
 */
@Service
public class CodigoIntentosService {

    public static final int MAX_INTENTOS = 3;
    public static final Duration BLOQUEO = Duration.ofMinutes(15);

    /** Fallos acumulados de un pedido y, si llegó al límite, hasta cuándo está bloqueado. */
    private static final class Registro {
        int fallos;
        Instant bloqueadoHasta;
    }

    private final Map<Integer, Registro> registros = new ConcurrentHashMap<>();

    /** Minutos (redondeados hacia arriba) que faltan para poder intentar de nuevo; 0 si el pedido no está bloqueado. */
    public synchronized long minutosDeBloqueo(int idPedido) {
        Registro r = registros.get(idPedido);
        if (r == null || r.bloqueadoHasta == null) {
            return 0;
        }
        long segundos = Duration.between(Instant.now(), r.bloqueadoHasta).getSeconds();
        if (segundos <= 0) {
            registros.remove(idPedido);      // el bloqueo terminó: el pedido recupera sus intentos
            return 0;
        }
        return (segundos + 59) / 60;
    }

    /** Anota un código incorrecto. Devuelve cuántos intentos quedan (0 = el pedido quedó bloqueado). */
    public synchronized int registrarFallo(int idPedido) {
        Registro r = registros.computeIfAbsent(idPedido, k -> new Registro());
        r.fallos++;
        if (r.fallos >= MAX_INTENTOS) {
            r.bloqueadoHasta = Instant.now().plus(BLOQUEO);
            return 0;
        }
        return MAX_INTENTOS - r.fallos;
    }

    /** Código correcto: se borra el contador del pedido. */
    public void limpiar(int idPedido) {
        registros.remove(idPedido);
    }
}
