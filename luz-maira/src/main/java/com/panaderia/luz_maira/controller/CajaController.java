package com.panaderia.luz_maira.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.panaderia.luz_maira.model.Caja;
import com.panaderia.luz_maira.security.UsuarioAutenticado;
import com.panaderia.luz_maira.service.CajaService;

/** /api/caja: historial de ventas presenciales y reporte de fin de turno. Solo para la cajera (ver SecurityConfig). */
@RestController
@RequestMapping("/api/caja")
public class CajaController {

    private final CajaService servicio;

    public CajaController(CajaService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/ventas")
    public List<Caja.Venta> ventas(@RequestParam(required = false) String desde,
                                   @RequestParam(required = false) String hasta) {
        return servicio.ventas(desde, hasta);
    }

    @GetMapping("/reporte")
    public Caja.Reporte reporte(@AuthenticationPrincipal UsuarioAutenticado usuario,
                                @RequestParam(required = false) String desde,
                                @RequestParam(required = false) String hasta,
                                @RequestParam(defaultValue = "true") boolean soloMias) {
        return servicio.reporte(usuario, desde, hasta, soloMias);
    }
}
