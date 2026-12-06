package com.panaderia.luz_maira.model;

import java.math.BigDecimal;
import java.util.List;

/** Modelos de lectura de la caja: historial de ventas presenciales y reporte de fin de turno. */
public final class Caja {

    private Caja() { }

    /** Una venta presencial del historial. */
    public record Venta(int id, String cajera, String fecha, String hora, String estado, BigDecimal total) { }

    /** Un producto del reporte: cuántas unidades se vendieron y cuánto ingresó (los regalos suman unidades pero no ingreso). */
    public record ProductoVendido(String producto, int unidades, BigDecimal ingreso) { }

    /** Reporte de fin de turno: totales del periodo y detalle por producto. */
    public record Reporte(String desde, String hasta, String cajera, int ventas, int unidades,
                          BigDecimal ingreso, List<ProductoVendido> productos) { }
}
