package com.panaderia.luz_maira.security;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Responsabilidad: recordar a qué usuarios se les retiró el rol y cuándo.
 * Una sesión ya abierta guarda el rol que tenía al iniciar; sin esto, un usuario al que se le retiró el rol
 * seguiría usando sus permisos hasta cerrar sesión. RolVigenteFilter consulta este registro en cada solicitud.
 * Los datos viven en memoria (igual que las sesiones, se reinician al apagar la aplicación).
 */
@Component
public class RolesRevocados {

    private final Map<Integer, Long> momento = new ConcurrentHashMap<>();

    /** Anota que, desde ahora, las sesiones abiertas de este usuario ya no valen. */
    public void registrar(int idUsuario) {
        momento.put(idUsuario, System.currentTimeMillis());
    }

    /** true si la sesión de este usuario se abrió antes de que le retiraran el rol. */
    public boolean sesionVencida(UsuarioAutenticado usuario) {
        Long t = momento.get(usuario.getId());
        return t != null && usuario.getDesde() <= t;
    }
}
