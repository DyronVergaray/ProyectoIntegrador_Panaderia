package com.panaderia.luz_maira.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.panaderia.luz_maira.dao.FlotaDAO;
import com.panaderia.luz_maira.dao.UsuarioDAO;
import com.panaderia.luz_maira.model.UsuarioForm;
import com.panaderia.luz_maira.security.RolesRevocados;

/**
 * Cuentas de usuario: crea usuarios (valida, cifra la contraseña, guarda credenciales + usuario en una transacción),
 * deja que cada usuario cambie su contraseña y permite al administrador retirar el rol de una cuenta.
 * Si el rol es Entregador, también crea su ficha de Conductor enlazada a la cuenta (cada entregador tiene sus credenciales).
 */
@Service
public class UsuarioService {

    private static final Logger log = LoggerFactory.getLogger(UsuarioService.class);
    private final UsuarioDAO dao;
    private final FlotaDAO flota;
    private final PasswordEncoder codificador;
    private final RolesRevocados revocados;

    public UsuarioService(UsuarioDAO dao, FlotaDAO flota, PasswordEncoder codificador, RolesRevocados revocados) {
        this.dao = dao;
        this.flota = flota;
        this.codificador = codificador;
        this.revocados = revocados;
    }

    /** Alta hecha por el administrador: el rol lo elige él. */
    @Transactional
    public int crear(UsuarioForm f, Integer idRol) {
        int id = crearCuenta(f, idRol);
        if ("Entregador".equals(dao.nombreRol(idRol))) {
            flota.crearConductor(id, f.primerNombre(), f.primerApellido(), f.segundoApellido(), f.telefono());
        }
        return id;
    }

    /** Crea solo la cuenta (credenciales + usuario), sin ficha de conductor. */
    @Transactional
    public int crearCuenta(UsuarioForm f, Integer idRol) {
        if (idRol == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Elige un rol");
        }
        String email = f.email().trim().toLowerCase();
        if (!dao.existeRol(idRol)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El rol seleccionado no existe");
        }
        if (dao.existeEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un usuario con ese correo");
        }
        if (f.telefono() != null && !f.telefono().isBlank() && dao.existeTelefono(f.telefono().trim(), null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un usuario con ese número de teléfono");
        }
        int idCredenciales = dao.insertarCredenciales(email, codificador.encode(f.password()));
        int id = dao.insertarUsuario(f, idRol, idCredenciales);
        log.info("Usuario creado: id={}, correo={}, idRol={}", id, email, idRol);
        return id;
    }

    /** Contraseña nueva para una cuenta existente. */
    @Transactional
    public void cambiarClave(int idUsuario, String clave) {
        dao.actualizarClave(idUsuario, codificador.encode(clave));
        log.info("Contraseña cambiada por el administrador: idUsuario={}", idUsuario);
    }

    /** Registro público: siempre crea un Cliente (el rol nunca lo decide quien se registra). */
    @Transactional
    public int registrarCliente(UsuarioForm f) {
        return crear(f, dao.idRolPorNombre("Cliente"));
    }

    /** ¿La contraseña escrita es la actual de esta cuenta? */
    public boolean claveActualCorrecta(int idUsuario, String clave) {
        String cifrada = dao.claveCifrada(idUsuario);
        return cifrada != null && codificador.matches(clave, cifrada);
    }

    /** El propio usuario cambia su contraseña (el controlador ya comprobó la actual). */
    @Transactional
    public void cambiarMiClave(int idUsuario, String nueva) {
        if (claveActualCorrecta(idUsuario, nueva)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La contraseña nueva debe ser distinta de la actual");
        }
        dao.actualizarClave(idUsuario, codificador.encode(nueva));
        log.info("Contraseña cambiada por su dueño: idUsuario={}", idUsuario);
    }

    /**
     * Retira el rol de una cuenta: vuelve a ser Cliente. El correo, la contraseña y el historial se conservan;
     * solo se pierden los permisos del rol. Devuelve el nombre del rol retirado.
     */
    @Transactional
    public String retirarRol(int idAdministrador, int idUsuario) {
        UsuarioDAO.Ficha u = dao.ficha(idUsuario);
        if (u == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El usuario no existe");
        }
        if (idUsuario == idAdministrador) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No puedes retirarte tu propio rol");
        }
        if ("Cliente".equals(u.rol())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Esta cuenta ya es Cliente: no tiene un rol que retirar");
        }
        if ("Administrador".equals(u.rol()) && dao.contarConRol(u.idRol()) <= 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede retirar al único administrador");
        }
        if ("Entregador".equals(u.rol())) {
            if (dao.entregasPendientes(idUsuario) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Este entregador tiene entregas pendientes. Reasígnalas o espera a que las entregue");
            }
            dao.desenlazarConductor(idUsuario);
        }
        dao.cambiarRol(idUsuario, dao.idRolPorNombre("Cliente"));
        revocados.registrar(idUsuario);   // si tiene sesión abierta, se le cierra en su próxima solicitud
        log.info("Rol retirado: idUsuario={}, correo={}, rolAnterior={}, por idAdministrador={}", idUsuario, u.email(), u.rol(), idAdministrador);
        return u.rol();
    }
}
