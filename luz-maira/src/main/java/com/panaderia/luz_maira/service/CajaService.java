package com.panaderia.luz_maira.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.panaderia.luz_maira.dao.CajaDAO;
import com.panaderia.luz_maira.model.Caja;
import com.panaderia.luz_maira.security.UsuarioAutenticado;

/**
 * Historial y reporte de fin de turno de la cajera. Las fechas llegan como "yyyy-MM-ddTHH:mm"
 * (formato de un campo datetime-local) y cualquiera de las dos puede faltar.
 */
@Service
public class CajaService {

    private final CajaDAO dao;

    public CajaService(CajaDAO dao) {
        this.dao = dao;
    }

    public List<Caja.Venta> ventas(String desde, String hasta) {
        Timestamp[] rango = rango(desde, hasta);
        return dao.ventas(rango[0], rango[1]);
    }

    /** soloMias = true: el reporte cuenta únicamente las ventas registradas por esta cajera (su turno). */
    public Caja.Reporte reporte(UsuarioAutenticado usuario, String desde, String hasta, boolean soloMias) {
        Timestamp[] rango = rango(desde, hasta);
        Integer idCajera = soloMias ? usuario.getId() : null;

        List<Caja.ProductoVendido> productos = dao.productosVendidos(rango[0], rango[1], idCajera);
        int ventas = dao.contarVentas(rango[0], rango[1], idCajera);
        int unidades = productos.stream().mapToInt(Caja.ProductoVendido::unidades).sum();
        BigDecimal ingreso = productos.stream().map(Caja.ProductoVendido::ingreso).reduce(BigDecimal.ZERO, BigDecimal::add);

        return new Caja.Reporte(desde, hasta, soloMias ? usuario.getNombre() : "Todas las cajeras",
                ventas, unidades, ingreso, productos);
    }

    /** Convierte desde / hasta en [inicio, fin): el fin suma un minuto para incluir el minuto elegido. */
    private Timestamp[] rango(String desde, String hasta) {
        LocalDateTime inicio = leer(desde);
        LocalDateTime fin = leer(hasta);
        if (inicio != null && fin != null && inicio.isAfter(fin)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El inicio no puede ser posterior al final");
        }
        return new Timestamp[] { inicio == null ? null : Timestamp.valueOf(inicio),
                                 fin == null ? null : Timestamp.valueOf(fin.plusMinutes(1)) };
    }

    private LocalDateTime leer(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(texto);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha u hora del filtro no es válida");
        }
    }
}
