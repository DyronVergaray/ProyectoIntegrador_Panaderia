package com.panaderia.luz_maira.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.panaderia.luz_maira.dao.EntregaDAO;
import com.panaderia.luz_maira.dao.FlotaDAO;
import com.panaderia.luz_maira.model.AsignacionForm;
import com.panaderia.luz_maira.model.Logistica;

/**
 * Flujo de los pedidos:
 *  - Virtual:               Pendiente --(despachador confirma con el código del cliente)--> Entregado
 *  - Delivery/Personalizado: Pendiente --(almacenero asigna conductor + vehículo)--> asignado
 *                            --(entregador confirma con el código del cliente)--> Entregado
 * El estado guardado en la BD sigue siendo Pendiente / Entregado; "asignado" es tener conductor y vehículo.
 */
@Service
public class EntregaService {

    private static final Logger log = LoggerFactory.getLogger(EntregaService.class);

    private final EntregaDAO dao;
    private final FlotaDAO flota;
    private final CodigoIntentosService intentos;

    public EntregaService(EntregaDAO dao, FlotaDAO flota, CodigoIntentosService intentos) {
        this.dao = dao;
        this.flota = flota;
        this.intentos = intentos;
    }

    // ---------- Listados (cada pantalla muestra los estados con sus propios nombres) ----------

    public List<Logistica.PedidoOperativo> paraDespacho() {
        return dao.paraDespacho().stream()
                .map(f -> aPedido(f, f.estado().equals("Pendiente") ? "Por despachar" : "Despachado")).toList();
    }

    public List<Logistica.PedidoOperativo> paraAsignacion() {
        return dao.paraAsignacion().stream()
                .map(f -> aPedido(f, f.estado().equals("Entregado") ? "Entregado" : f.asignado() ? "Asignado" : "Por asignar")).toList();
    }

    /** Pedidos del entregador que inició sesión (si su cuenta no está enlazada a un conductor, no ve ninguno). */
    public List<Logistica.PedidoOperativo> paraEntrega(int idUsuario) {
        Integer idConductor = flota.idConductorDeUsuario(idUsuario);
        if (idConductor == null) {
            return List.of();
        }
        return dao.paraEntrega(idConductor).stream()
                .map(f -> aPedido(f, f.estado().equals("Entregado") ? "Entregado" : "Por entregar")).toList();
    }

    public Logistica.Recursos recursosDisponibles() {
        return new Logistica.Recursos(dao.conductoresDisponibles(), dao.vehiculosDisponibles());
    }

    private Logistica.PedidoOperativo aPedido(EntregaDAO.Fila f, String estado) {
        return new Logistica.PedidoOperativo(f.id(), f.cliente(), f.tipo(), f.fechaSolicitud(), f.fechaEntrega(),
                f.horaEntrega(), f.direccion(), estado, f.conductor(), f.vehiculo());
    }

    // ---------- Acciones ----------

    /** El almacenero asigna un pedido Delivery / Personalizado a un conductor y un vehículo disponibles. */
    @Transactional
    public void asignar(AsignacionForm f) {
        EntregaDAO.Ficha ficha = ficha(f.idPedido());
        if (!esReparto(ficha)) {
            throw error("Solo los pedidos Delivery o Personalizados se asignan a un conductor");
        }
        if (!ficha.estado().equals("Pendiente")) {
            throw error("Ese pedido ya no está pendiente");
        }
        if (ficha.asignado()) {
            throw error("Ese pedido ya tiene conductor y vehículo asignados");
        }
        // Si otra persona asignó el mismo conductor o vehículo hace un instante, se cancela todo (rollback)
        if (!dao.ocuparConductor(f.idConductor())) {
            throw error("El conductor ya no está disponible. Elige otro.");
        }
        if (!dao.ocuparVehiculo(f.idVehiculo())) {
            throw error("El vehículo ya no está disponible. Elige otro.");
        }
        dao.asignar(f.idPedido(), f.idConductor(), f.idVehiculo());
        log.info("Pedido {} asignado: conductor={}, vehículo={}", f.idPedido(), f.idConductor(), f.idVehiculo());
    }

    /** El despachador entrega un pedido Virtual cuando el cliente muestra su código. */
    @Transactional
    public void confirmarDespacho(int idPedido, String codigo) {
        EntregaDAO.Ficha ficha = ficha(idPedido);
        if (!ficha.tipo().equals("Virtual")) {
            throw error("Este pedido no es Virtual");
        }
        validarPendienteYCodigo(idPedido, ficha, codigo);
        dao.marcarEntregado(idPedido);
        log.info("Pedido virtual {} despachado", idPedido);
    }

    /** El entregador cierra un Delivery / Personalizado cuando el cliente muestra su código. */
    @Transactional
    public void confirmarEntrega(int idUsuario, int idPedido, String codigo) {
        EntregaDAO.Ficha ficha = ficha(idPedido);
        Integer idConductor = flota.idConductorDeUsuario(idUsuario);
        if (idConductor == null || !dao.esDelConductor(idPedido, idConductor)) {
            log.warn("Usuario {} intentó confirmar el pedido {} que no es suyo", idUsuario, idPedido);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Este pedido no está asignado a ti");
        }
        if (!esReparto(ficha)) {
            throw error("Este pedido no es Delivery ni Personalizado");
        }
        if (!ficha.asignado()) {
            throw error("El almacén aún no asignó conductor y vehículo a este pedido");
        }
        validarPendienteYCodigo(idPedido, ficha, codigo);
        dao.marcarEntregado(idPedido);
        dao.liberarRecursos(idPedido);
        log.info("Pedido {} entregado; conductor y vehículo quedan disponibles", idPedido);
    }

    private void validarPendienteYCodigo(int idPedido, EntregaDAO.Ficha ficha, String codigo) {
        if (!ficha.estado().equals("Pendiente")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este pedido ya fue entregado o cancelado");
        }
        // 1) ¿El pedido está bloqueado por demasiados intentos? Ni siquiera se compara el código.
        long minutos = intentos.minutosDeBloqueo(idPedido);
        if (minutos > 0) {
            throw bloqueado(minutos);
        }
        // 2) Código incorrecto: se cuenta el intento (máximo 3 por pedido)
        if (ficha.codigo() == null || !ficha.codigo().equals(codigo)) {
            int quedan = intentos.registrarFallo(idPedido);
            log.warn("Código incorrecto al confirmar el pedido {} (quedan {} intentos)", idPedido, quedan);
            if (quedan == 0) {
                throw bloqueado(CodigoIntentosService.BLOQUEO.toMinutes());
            }
            throw error("El código no coincide con el del pedido. Te " + (quedan == 1 ? "queda 1 intento." : "quedan " + quedan + " intentos."));
        }
        intentos.limpiar(idPedido);          // código correcto: el contador vuelve a cero
    }

    /** 429: el pedido quedó bloqueado tras CodigoIntentosService.MAX_INTENTOS códigos incorrectos. */
    private ResponseStatusException bloqueado(long minutos) {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Pedido bloqueado por "
                + CodigoIntentosService.MAX_INTENTOS + " intentos con código incorrecto. Vuelve a intentar en "
                + minutos + (minutos == 1 ? " minuto." : " minutos."));
    }

    private EntregaDAO.Ficha ficha(int idPedido) {
        EntregaDAO.Ficha ficha = dao.ficha(idPedido);
        if (ficha == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El pedido no existe");
        }
        return ficha;
    }

    private boolean esReparto(EntregaDAO.Ficha ficha) {
        return ficha.tipo().equals("Delivery") || ficha.tipo().equals("Personalizado");
    }

    private ResponseStatusException error(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }
}
