package com.panaderia.luz_maira.service;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.sun.management.OperatingSystemMXBean;

/**
 * Vigilante del sistema: escribe en el log las alertas de la tabla de monitoreo con el formato
 *     14:10:40 WARN Memoria al 91 %
 * Umbrales (iguales a la tabla): hasta 70 % = normal (INFO), de 70 a 90 % = WARN, desde 90 % = ERROR (crítico).
 *   - Cada 5 min: CPU, memoria, disco y si responden SQL Server y MongoDB.
 *   - Cada hora:  porcentaje de solicitudes fallidas y accesos fallidos de la última hora, y un resumen normal.
 *   - Cada día:   cuántos pedidos se registraron ayer.
 * Los contadores (solicitudes y accesos fallidos) los alimenta LatenciaFilter.
 */
@Service
public class MonitoreoService {

    private static final Logger log = LoggerFactory.getLogger(MonitoreoService.class);

    private static final int ADVERTENCIA = 70;           // % desde el cual es WARN
    private static final int CRITICO = 90;               // % desde el cual es ERROR
    private static final double FALLOS_WARN = 2;         // % de solicitudes fallidas: 2-5 WARN, 5 o más ERROR
    private static final double FALLOS_CRITICO = 5;
    private static final int MIN_SOLICITUDES = 20;       // con menos solicitudes el porcentaje no es confiable
    private static final int ACCESOS_WARN = 20;          // accesos fallidos por hora: 20-100 WARN, 100 o más ERROR
    private static final int ACCESOS_CRITICO = 100;
    private static final int REPETIR_CADA = 6;           // mientras siga mal, se repite el aviso cada 6 revisiones (30 min)
    private static final int SEGUNDOS_BD = 5;            // tiempo máximo que se espera a una base de datos

    private final JdbcTemplate jdbc;
    private final MongoTemplate mongo;
    private final OperatingSystemMXBean sistema = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    private final ExecutorService hilos = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "monitoreo");
        t.setDaemon(true);
        return t;
    });

    private final AtomicInteger solicitudes = new AtomicInteger();
    private final AtomicInteger solicitudesFallidas = new AtomicInteger();
    private final AtomicInteger accesosFallidos = new AtomicInteger();
    private final Map<String, Integer> nivelAnterior = new ConcurrentHashMap<>();   // 0 normal, 1 warn, 2 error
    private final Map<String, Integer> repeticiones = new ConcurrentHashMap<>();
    private final Map<String, Boolean> baseCaida = new ConcurrentHashMap<>();

    public MonitoreoService(JdbcTemplate jdbc, MongoTemplate mongo) {
        this.jdbc = jdbc;
        this.mongo = mongo;
    }

    // ---------- Contadores (los llama LatenciaFilter) ----------
    public void registrarSolicitud(boolean fallida) {
        solicitudes.incrementAndGet();
        if (fallida) {
            solicitudesFallidas.incrementAndGet();
        }
    }

    public void registrarAccesoFallido() {
        accesosFallidos.incrementAndGet();
    }

    // ---------- Cada 5 minutos: recursos del servidor ----------
    @Scheduled(initialDelay = 60_000, fixedDelay = 300_000)
    public void vigilarRecursos() {
        try {
            evaluar("CPU", porcentajeCpu());
            evaluar("Memoria", porcentajeMemoria());
            evaluar("Disco", porcentajeDisco());
        } catch (Exception e) {
            log.warn("No se pudieron medir los recursos del servidor: {}", e.getMessage());
        }
    }

    /** Escribe el aviso según el nivel. Solo repite mientras el problema continúa, para no llenar el log. */
    private void evaluar(String recurso, int porcentaje) {
        if (porcentaje < 0) {
            return;                                         // el sistema operativo no entregó la medida
        }
        int nivel = porcentaje >= CRITICO ? 2 : porcentaje > ADVERTENCIA ? 1 : 0;
        int antes = nivelAnterior.getOrDefault(recurso, 0);
        int veces = nivel == 0 ? 0 : repeticiones.merge(recurso, 1, Integer::sum);
        nivelAnterior.put(recurso, nivel);
        if (nivel == 0) {
            repeticiones.remove(recurso);
            if (antes > 0) {
                log.info("{} volvió a la normalidad: {} %", recurso, porcentaje);
            }
            return;
        }
        boolean avisar = nivel != antes || veces % REPETIR_CADA == 0;
        if (avisar && nivel == 2) {
            log.error("{} al {} %", recurso, porcentaje);
        } else if (avisar) {
            log.warn("{} al {} %", recurso, porcentaje);
        }
    }

    private int porcentajeCpu() {
        double carga = sistema.getCpuLoad();                // 0.0 a 1.0; negativo si todavía no hay medida
        return carga < 0 ? -1 : (int) Math.round(carga * 100);
    }

    private int porcentajeMemoria() {
        long total = sistema.getTotalMemorySize();
        return total <= 0 ? -1 : (int) Math.round((total - sistema.getFreeMemorySize()) * 100.0 / total);
    }

    private int porcentajeDisco() {
        File unidad = new File(".").getAbsoluteFile();
        long total = unidad.getTotalSpace();
        return total <= 0 ? -1 : (int) Math.round((total - unidad.getUsableSpace()) * 100.0 / total);
    }

    // ---------- Cada 5 minutos: bases de datos ----------
    @Scheduled(initialDelay = 30_000, fixedDelay = 300_000)
    public void vigilarBasesDeDatos() {
        probar("SQL Server", () -> jdbc.queryForObject("SELECT 1", Integer.class));
        probar("MongoDB", () -> mongo.executeCommand("{ ping: 1 }"));
    }

    /** Hace una consulta mínima con tiempo máximo. Avisa al caerse y cuando vuelve. */
    private void probar(String nombre, Callable<Object> consulta) {
        Future<Object> futuro = hilos.submit(consulta);
        boolean responde;
        try {
            futuro.get(SEGUNDOS_BD, TimeUnit.SECONDS);
            responde = true;
        } catch (Exception e) {
            futuro.cancel(true);
            responde = false;
        }
        boolean estabaCaida = baseCaida.getOrDefault(nombre, false);
        if (!responde) {
            baseCaida.put(nombre, true);
            if (!estabaCaida || repeticiones.merge("bd-" + nombre, 1, Integer::sum) % REPETIR_CADA == 0) {
                log.error("{} sin conexión", nombre);
            }
        } else if (estabaCaida) {
            baseCaida.put(nombre, false);
            repeticiones.remove("bd-" + nombre);
            log.info("{} volvió a responder", nombre);
        }
    }

    // ---------- Cada hora: solicitudes fallidas, accesos fallidos y resumen ----------
    @Scheduled(cron = "0 0 * * * *")
    public void resumenPorHora() {
        int total = solicitudes.getAndSet(0);
        int fallidas = solicitudesFallidas.getAndSet(0);
        int accesos = accesosFallidos.getAndSet(0);

        if (total >= MIN_SOLICITUDES) {
            double porcentaje = fallidas * 100.0 / total;
            String texto = "Solicitudes fallidas: " + Math.round(porcentaje * 10) / 10.0 + " % (" + fallidas + " de " + total + ")";
            if (porcentaje >= FALLOS_CRITICO) {
                log.error(texto);
            } else if (porcentaje >= FALLOS_WARN) {
                log.warn(texto);
            }
        }
        if (accesos >= ACCESOS_CRITICO) {
            log.error("Posible ataque: {} accesos fallidos en la última hora", accesos);
        } else if (accesos >= ACCESOS_WARN) {
            log.warn("{} accesos fallidos en la última hora", accesos);
        }
        int cpu = porcentajeCpu();
        log.info("Resumen de la hora: CPU {} %, memoria {} %, disco {} %, {} solicitudes",
                Math.max(cpu, 0), Math.max(porcentajeMemoria(), 0), Math.max(porcentajeDisco(), 0), total);
    }

    // ---------- Cada día: pedidos registrados ----------
    @Scheduled(cron = "0 5 0 * * *")
    public void pedidosDeAyer() {
        try {
            LocalDate ayer = LocalDate.now().minusDays(1);
            Integer pedidos = jdbc.queryForObject("SELECT COUNT(*) FROM Pedido_Gestion WHERE pedido_fecha = ?", Integer.class, java.sql.Date.valueOf(ayer));
            Integer anteayer = jdbc.queryForObject("SELECT COUNT(*) FROM Pedido_Gestion WHERE pedido_fecha = ?", Integer.class, java.sql.Date.valueOf(ayer.minusDays(1)));
            if (pedidos == null || pedidos == 0) {
                log.warn("Ningún pedido registrado ayer");
            } else if (anteayer != null && anteayer >= 4 && pedidos < anteayer / 2) {
                log.warn("Pedidos registrados ayer: {} (el día anterior fueron {})", pedidos, anteayer);
            } else {
                log.info("Pedidos registrados ayer: {}", pedidos);
            }
        } catch (Exception e) {
            log.error("No se pudo contar los pedidos de ayer: {}", e.getMessage());
        }
    }
}
