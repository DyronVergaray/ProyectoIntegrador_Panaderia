package com.panaderia.luz_maira.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Reporte de análisis del administrador: todo lo que el dashboard muestra además de los gráficos interactivos
 * (ventas por categoría/día/hora, stock, proveedores, calificaciones, clientes, entregas, promociones...).
 * Es solo un "contenedor" de datos ya calculados: el servicio lo arma y el front lo dibuja.
 * Las secciones que vienen de MongoDB (calidad, personalizados) son null si la base no respondió.
 */
public record Analisis(Dashboard.Rango rango, Resumen resumen, List<Decision> decisiones,
                       List<Categoria> categorias, List<DiaSemana> diasSemana, List<Hora> horas, List<Tipo> tipos,
                       List<StockProducto> productosEnRiesgo, SinVentas sinVentas, List<UsoPromocion> promociones,
                       List<MateriaDetalle> materias, Gastos gastos,
                       Calidad calidad, Clientes clientes, Entregas entregas, Personalizados personalizados) {

    /** Números grandes de la portada del reporte. calificacion y recomienda son null si aún no hay calificaciones. */
    public record Resumen(BigDecimal ventas, int pedidos, BigDecimal ticketPromedio, int cancelados, double tasaCancelacion,
                          Double calificacion, Double recomienda, BigDecimal gastoProveedores, Double gastoSobreVentas,
                          int atrasados) { }

    /** Una recomendación para el administrador. nivel: alta | media | info. enlace puede ser null. */
    public record Decision(String nivel, String titulo, String detalle, String enlace) { }

    public record Categoria(String nombre, long unidades, BigDecimal ventas, double porcentaje) { }

    /** promedio = ventas totales del día de la semana / cuántas veces ocurrió en el periodo. */
    public record DiaSemana(String dia, BigDecimal promedio, BigDecimal total, int pedidos, boolean mejor) { }

    /** Hora en que el cliente pidió recibir/recoger su pedido. */
    public record Hora(int hora, String etiqueta, int pedidos, BigDecimal ventas) { }

    public record Tipo(String tipo, int pedidos, BigDecimal ventas, int cancelados, double tasaCancelacion) { }

    /** estado: Agotado | Bajo mínimo | Se agota pronto. diasDeStock es null si no se vendió nada. */
    public record StockProducto(String nombre, int stock, Integer minimo, long vendidas, Double diasDeStock, String estado) { }

    public record ProductoQuieto(String nombre, String categoria, Integer stock) { }

    /** Productos del catálogo que no se vendieron nada en el periodo (total real; la lista trae solo los primeros). */
    public record SinVentas(int total, List<ProductoQuieto> productos) { }

    public record UsoPromocion(String promocion, String producto, int pedidos, int veces, int unidades, BigDecimal costo) { }

    /** estado: Agotada | Bajo mínimo | Se agota pronto | Sin movimiento | Normal */
    public record MateriaDetalle(String nombre, String unidad, BigDecimal consumo, BigDecimal stock, BigDecimal minimo,
                                 Double consumoDiario, Double diasDeStock, String estado) { }

    public record GastoProveedor(String proveedor, int compras, BigDecimal total, double porcentaje) { }

    /** Lo gastado en proveedores en el periodo: materias primas solicitadas + productos que ingresaron ya terminados. */
    public record Gastos(BigDecimal total, int compras, int enCamino, List<GastoProveedor> proveedores) { }

    public record Comentario(int idPedido, double estrellas, boolean recomienda, String texto, String fecha) { }

    /** Calificaciones de los clientes (MongoDB). distribucion: cantidad de calificaciones con 1, 2, 3, 4 y 5 estrellas. */
    public record Calidad(int total, double participacion, double promedio, double compra, double entrega, double atencion,
                          double calidad, double recomienda, String aspectoDebil, List<Integer> distribucion,
                          List<Comentario> comentarios) { }

    public record TopCliente(String nombre, int pedidos, BigDecimal total, boolean nuevo) { }

    public record Clientes(int atendidos, int nuevos, int recurrentes, List<TopCliente> top) { }

    public record Repartidor(String nombre, int asignados, int entregados, int pendientes, double efectividad) { }

    public record Atrasado(int idPedido, String fecha, String tipo, String cliente, int diasDeRetraso) { }

    public record Entregas(List<Repartidor> repartidores, int atrasados, List<Atrasado> detalle) { }

    /** Pedidos personalizados (MongoDB). sinResponder cuenta TODAS las solicitudes que aún esperan respuesta, sin importar el periodo. */
    public record Personalizados(int solicitudes, int aceptadas, int rechazadas, int canceladas, int sinResponder,
                                 double tasaAceptacion, BigDecimal cotizado) { }
}
