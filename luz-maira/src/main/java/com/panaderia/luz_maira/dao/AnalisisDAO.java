package com.panaderia.luz_maira.dao;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Consultas SQL del reporte de análisis (patrón DAO: aquí solo hay SQL, ninguna regla de negocio).
 * Todas reciben el periodo desde/hasta. Las ventas nunca cuentan pedidos Cancelados.
 * Los "records" de abajo son filas crudas: el servicio las convierte en el modelo final.
 */
@Repository
public class AnalisisDAO extends BaseDAO {

    private static final String VENTAS = " FROM Pedido_Gestion pg "
            + "JOIN Carrito c ON c.id_carrito = pg.id_carrito "
            + "JOIN Carrito_Objetos co ON co.id_carrito = c.id_carrito "
            + "JOIN Producto p ON p.id_producto = co.id_producto ";
    private static final String PERIODO = " pg.pedido_fecha BETWEEN ? AND ? ";
    private static final String SIN_CANCELADOS = " AND pg.estado_pedido <> 'Cancelado' ";
    private static final String ELIMINADO = "Producto eliminado";     // categoría de la baja lógica de productos

    public record Conteo(int total, int cancelados, int entregados, int pendientes) { }
    public record FilaCategoria(String nombre, long unidades, BigDecimal ventas) { }
    public record FilaDia(int diaSemana, int pedidos, BigDecimal ventas) { }
    public record FilaHora(int hora, int pedidos, BigDecimal ventas) { }
    public record FilaTipo(String tipo, int pedidos, BigDecimal ventas, int cancelados) { }
    public record FilaStock(String nombre, int stock, Integer minimo, long vendidas) { }
    public record FilaQuieto(String nombre, String categoria, Integer stock) { }
    public record FilaMateria(String nombre, String unidad, BigDecimal consumo, BigDecimal stock, BigDecimal minimo) { }
    public record FilaGasto(String proveedor, int compras, BigDecimal total, int enCamino) { }
    public record FilaCliente(String nombre, int pedidos, BigDecimal total, boolean nuevo) { }
    public record FilaRepartidor(String nombre, int asignados, int entregados, int pendientes) { }
    public record FilaAtraso(int idPedido, String fecha, String tipo, String cliente, int dias) { }
    public record FilaPromocion(String promocion, String producto, int pedidos, int veces, int unidades, BigDecimal costo) { }

    public AnalisisDAO(JdbcTemplate jdbc) {
        super(jdbc);
    }

    private static Object[] fechas(LocalDate desde, LocalDate hasta) {
        return new Object[]{Date.valueOf(desde), Date.valueOf(hasta)};
    }

    // ---------- Pedidos y ventas ----------
    public Conteo conteoPedidos(LocalDate desde, LocalDate hasta) {
        return jdbc.queryForObject("SELECT COUNT(*), "
                + "ISNULL(SUM(CASE WHEN estado_pedido = 'Cancelado' THEN 1 ELSE 0 END), 0), "
                + "ISNULL(SUM(CASE WHEN estado_pedido = 'Entregado' THEN 1 ELSE 0 END), 0), "
                + "ISNULL(SUM(CASE WHEN estado_pedido = 'Pendiente' THEN 1 ELSE 0 END), 0) "
                + "FROM Pedido_Gestion WHERE pedido_fecha BETWEEN ? AND ?",
                (rs, n) -> new Conteo(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4)), fechas(desde, hasta));
    }

    public BigDecimal ventasTotales(LocalDate desde, LocalDate hasta) {
        return jdbc.queryForObject("SELECT ISNULL(SUM(co.cantidad * co.precio), 0)" + VENTAS
                + "WHERE" + PERIODO + SIN_CANCELADOS, BigDecimal.class, fechas(desde, hasta));
    }

    public List<FilaCategoria> categorias(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT cp.nombre_categoria, SUM(co.cantidad), SUM(co.cantidad * co.precio)" + VENTAS
                + "JOIN Categoria_Producto cp ON cp.id_categoriaProducto = p.id_categoriaProducto "
                + "WHERE" + PERIODO + SIN_CANCELADOS + "GROUP BY cp.nombre_categoria ORDER BY SUM(co.cantidad * co.precio) DESC",
                (rs, n) -> new FilaCategoria(rs.getString(1), rs.getLong(2), rs.getBigDecimal(3)), fechas(desde, hasta));
    }

    /** diaSemana: 0 = lunes ... 6 = domingo (el 1-ene-1900 fue lunes, así no depende del idioma del servidor SQL). */
    public List<FilaDia> diasSemana(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT DATEDIFF(day, '19000101', pg.pedido_fecha) % 7, COUNT(DISTINCT pg.id_pedido), "
                + "SUM(co.cantidad * co.precio)" + VENTAS + "WHERE" + PERIODO + SIN_CANCELADOS
                + "GROUP BY DATEDIFF(day, '19000101', pg.pedido_fecha) % 7",
                (rs, n) -> new FilaDia(rs.getInt(1), rs.getInt(2), rs.getBigDecimal(3)), fechas(desde, hasta));
    }

    /** Hora de entrega/recojo que pidió el cliente (hora_asignada). */
    public List<FilaHora> horas(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT DATEPART(hour, pg.hora_asignada), COUNT(DISTINCT pg.id_pedido), SUM(co.cantidad * co.precio)"
                + VENTAS + "WHERE" + PERIODO + SIN_CANCELADOS + "GROUP BY DATEPART(hour, pg.hora_asignada) ORDER BY 1",
                (rs, n) -> new FilaHora(rs.getInt(1), rs.getInt(2), rs.getBigDecimal(3)), fechas(desde, hasta));
    }

    public List<FilaTipo> tipos(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT tp.nombre_tipo, COUNT(DISTINCT pg.id_pedido), "
                + "SUM(CASE WHEN pg.estado_pedido <> 'Cancelado' THEN co.cantidad * co.precio ELSE 0 END), "
                + "COUNT(DISTINCT CASE WHEN pg.estado_pedido = 'Cancelado' THEN pg.id_pedido END)" + VENTAS
                + "JOIN Tipo_Pedido tp ON tp.id_tipo = pg.id_tipo WHERE" + PERIODO
                + "GROUP BY tp.nombre_tipo ORDER BY COUNT(DISTINCT pg.id_pedido) DESC",
                (rs, n) -> new FilaTipo(rs.getString(1), rs.getInt(2), rs.getBigDecimal(3), rs.getInt(4)), fechas(desde, hasta));
    }

    // ---------- Productos ----------
    /** Productos que controlan stock (los panes no) con lo que se vendió en el periodo. */
    public List<FilaStock> stockProductos(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT p.nombre_producto, p.stock, p.stock_minimo, ISNULL(v.unidades, 0) "
                + "FROM Producto p JOIN Categoria_Producto cp ON cp.id_categoriaProducto = p.id_categoriaProducto "
                + "LEFT JOIN (SELECT co.id_producto, SUM(co.cantidad) AS unidades FROM Carrito_Objetos co "
                + "           JOIN Carrito c ON c.id_carrito = co.id_carrito "
                + "           JOIN Pedido_Gestion pg ON pg.id_carrito = c.id_carrito "
                + "           WHERE" + PERIODO + SIN_CANCELADOS + "GROUP BY co.id_producto) v ON v.id_producto = p.id_producto "
                + "WHERE p.stock IS NOT NULL AND cp.nombre_categoria <> ?",
                (rs, n) -> new FilaStock(rs.getString(1), rs.getInt(2), (Integer) rs.getObject(3), rs.getLong(4)),
                Date.valueOf(desde), Date.valueOf(hasta), ELIMINADO);
    }

    /** Productos activos del catálogo sin ninguna venta en el periodo. */
    public List<FilaQuieto> sinVentas(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT p.nombre_producto, cp.nombre_categoria, p.stock "
                + "FROM Producto p JOIN Categoria_Producto cp ON cp.id_categoriaProducto = p.id_categoriaProducto "
                + "WHERE cp.nombre_categoria <> ? AND NOT EXISTS (SELECT 1 FROM Carrito_Objetos co "
                + "   JOIN Carrito c ON c.id_carrito = co.id_carrito JOIN Pedido_Gestion pg ON pg.id_carrito = c.id_carrito "
                + "   WHERE co.id_producto = p.id_producto AND" + PERIODO + SIN_CANCELADOS + ") ORDER BY p.nombre_producto",
                (rs, n) -> new FilaQuieto(rs.getString(1), rs.getString(2), (Integer) rs.getObject(3)),
                ELIMINADO, Date.valueOf(desde), Date.valueOf(hasta));
    }

    /** Promociones aplicadas a pedidos del periodo, con el costo aproximado de lo regalado (a precio de lista). */
    public List<FilaPromocion> promociones(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT pp.nombre_promocion, pp.producto, COUNT(DISTINCT pp.id_pedido), SUM(pp.veces), SUM(pp.cantidad), "
                + "SUM(pp.cantidad * ISNULL(pr.precio_unitario, 0)) "
                + "FROM Pedido_Promocion pp JOIN Pedido_Gestion pg ON pg.id_pedido = pp.id_pedido "
                + "LEFT JOIN Producto pr ON pr.nombre_producto = pp.producto "
                + "WHERE" + PERIODO + SIN_CANCELADOS + "GROUP BY pp.nombre_promocion, pp.producto ORDER BY SUM(pp.cantidad) DESC",
                (rs, n) -> new FilaPromocion(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getBigDecimal(6)),
                fechas(desde, hasta));
    }

    // ---------- Materias primas y proveedores ----------
    /** Todas las materias primas con su consumo del periodo (las entradas "Ingreso..." no son consumo). */
    public List<FilaMateria> materias(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT m.nombre_materia, u.nombre_medicion, ISNULL(k.consumo, 0), "
                + "TRY_CAST(m.stock AS DECIMAL(12, 2)), m.stock_minimo "
                + "FROM Materia_P m JOIN Medicion u ON u.id_medicion = m.id_medicion "
                + "LEFT JOIN (SELECT lm.id_materia_P, SUM(lm.cantidad_materia) AS consumo FROM Lista_Materia lm "
                + "           JOIN Registro_Diario rd ON rd.id_RegistroDiario = lm.id_RegistroDiario "
                + "           WHERE rd.fecha BETWEEN ? AND ? AND ISNULL(lm.descripcion, '') NOT LIKE 'Ingreso%' "
                + "           GROUP BY lm.id_materia_P) k ON k.id_materia_P = m.id_materia_P "
                + "ORDER BY m.nombre_materia",
                (rs, n) -> new FilaMateria(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5)),
                fechas(desde, hasta));
    }

    /** Solicitudes de materia prima a proveedores en el periodo. */
    public List<FilaGasto> gastoSolicitudes(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT pr.nombre_proveedor, COUNT(*), SUM(s.precio_solicitud), "
                + "SUM(CASE WHEN s.estado_solicitud = 'En camino' THEN 1 ELSE 0 END) "
                + "FROM Proveedor_solicitudes s JOIN Proveedor_identidad pr ON pr.id_proveedor = s.id_proveedor "
                + "WHERE s.fecha_solicitado BETWEEN ? AND ? GROUP BY pr.nombre_proveedor",
                (rs, n) -> new FilaGasto(rs.getString(1), rs.getInt(2), rs.getBigDecimal(3), rs.getInt(4)), fechas(desde, hasta));
    }

    /** Productos terminados que llegaron de proveedores (tabla Ingreso_Producto, script 14). */
    public List<FilaGasto> gastoIngresos(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT pr.nombre_proveedor, COUNT(*), SUM(ISNULL(i.costo_total, 0)), 0 "
                + "FROM Ingreso_Producto i JOIN Proveedor_identidad pr ON pr.id_proveedor = i.id_proveedor "
                + "WHERE CAST(i.fecha AS DATE) BETWEEN ? AND ? GROUP BY pr.nombre_proveedor",
                (rs, n) -> new FilaGasto(rs.getString(1), rs.getInt(2), rs.getBigDecimal(3), rs.getInt(4)), fechas(desde, hasta));
    }

    // ---------- Clientes ----------
    /** Clientes con pedidos en el periodo (sin ventas de caja). nuevo = no tenía ningún pedido antes del periodo. */
    public List<FilaCliente> clientes(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT u.id_usuario, u.primer_nombre + ' ' + u.primer_apellido, COUNT(DISTINCT pg.id_pedido), "
                + "SUM(co.cantidad * co.precio), "
                + "CASE WHEN EXISTS (SELECT 1 FROM Carrito c2 JOIN Pedido_Gestion pg2 ON pg2.id_carrito = c2.id_carrito "
                + "                  WHERE c2.id_usuario = u.id_usuario AND pg2.pedido_fecha < ?) THEN 0 ELSE 1 END"
                + VENTAS + "JOIN Usuario u ON u.id_usuario = c.id_usuario JOIN Tipo_Pedido tp ON tp.id_tipo = pg.id_tipo "
                + "WHERE" + PERIODO + SIN_CANCELADOS + "AND tp.nombre_tipo <> 'Presencial' "
                + "GROUP BY u.id_usuario, u.primer_nombre, u.primer_apellido ORDER BY SUM(co.cantidad * co.precio) DESC",
                (rs, n) -> new FilaCliente(rs.getString(2), rs.getInt(3), rs.getBigDecimal(4), rs.getInt(5) == 1),
                Date.valueOf(desde), Date.valueOf(desde), Date.valueOf(hasta));
    }

    // ---------- Entregas ----------
    public List<FilaRepartidor> repartidores(LocalDate desde, LocalDate hasta) {
        return jdbc.query("SELECT cd.primer_nombre + ' ' + cd.primer_apellido, COUNT(*), "
                + "SUM(CASE WHEN pg.estado_pedido = 'Entregado' THEN 1 ELSE 0 END), "
                + "SUM(CASE WHEN pg.estado_pedido = 'Pendiente' THEN 1 ELSE 0 END) "
                + "FROM Pedido_Conductor pc JOIN Pedido_Gestion pg ON pg.id_pedido = pc.id_pedido "
                + "JOIN Conductor cd ON cd.id_Conductor = pc.id_conductor "
                + "WHERE" + PERIODO + SIN_CANCELADOS + "GROUP BY cd.id_Conductor, cd.primer_nombre, cd.primer_apellido "
                + "ORDER BY COUNT(*) DESC",
                (rs, n) -> new FilaRepartidor(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4)), fechas(desde, hasta));
    }

    /** Pedidos aún Pendientes cuya fecha de entrega ya pasó (no depende del periodo: es lo que hay que atender hoy). */
    public List<FilaAtraso> atrasados() {
        return jdbc.query("SELECT pg.id_pedido, CONVERT(VARCHAR(10), pg.fecha_asignada, 23), tp.nombre_tipo, "
                + "u.primer_nombre + ' ' + u.primer_apellido, DATEDIFF(day, pg.fecha_asignada, CAST(GETDATE() AS DATE)) "
                + "FROM Pedido_Gestion pg JOIN Carrito c ON c.id_carrito = pg.id_carrito "
                + "JOIN Usuario u ON u.id_usuario = c.id_usuario JOIN Tipo_Pedido tp ON tp.id_tipo = pg.id_tipo "
                + "WHERE pg.estado_pedido = 'Pendiente' AND pg.fecha_asignada < CAST(GETDATE() AS DATE) "
                + "ORDER BY pg.fecha_asignada",
                (rs, n) -> new FilaAtraso(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5)));
    }
}
